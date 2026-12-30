# Rejected & Retired Optimizations

A core principle of IJWFPS is **no sunk-cost fallacy**: every optimization—no matter how clever it looks on paper or how fast it runs in an isolated microbenchmark—must prove real in-game value and 1:1 vanilla parity under controlled Leave-One-Out (LOO) ablations. Anything that breaks parity, regresses real gameplay, or fails to beat measurement noise is permanently deleted from the codebase.

This page documents every major optimization IJWFPS investigated and removed across **V3.0.1**, **V3.5.0**, **V4.0.0**, and **V5.0.0**.

---

## 1. The V3.0.1 Audio Bug Post-Mortem (`AL_STOPPED` vs. `AL_INITIAL`)

- **What happened:** In IJWFPS `3.0.0`, an OpenAL `Channel` source pool (`LibraryChannelPoolMixin` + `IjwfpsChannelPoolAccess`) attempted to recycle OpenAL source IDs instead of letting `Library` destroy and recreate them. Players reported sounds randomly dropping ~30–40% of the time (chewing sounds, block-breaking hits, mob critical hits/deaths, water splash entry/exit) and completely silent background music.
- **Root cause (verified via live audio event logging):** When recycling a finished OpenAL source back into the pool, IJWFPS called `alSourceStop` on it—leaving the OpenAL source in state **`AL_STOPPED` (`4116`)** instead of **`AL_INITIAL` (`4113`)**. Whenever an uncached sound buffer or background music stream loaded asynchronously across a tick boundary, vanilla's `ChannelAccess.scheduleTick()` checked `channel.stopped()` (which returns `true` for `AL_STOPPED`!), immediately released the handle, and nulled it before `SoundEngine` ever called `play()`.
- **Fix & lasting lesson:** `3.0.1` deleted OpenAL source pooling completely, and `3.5.0` removed the remaining audio mixins to leave Minecraft's audio path 100% vanilla (`Domain D8 = 0 mixins`). V4 also introduced the automated **Layer 4 Audio Differential Oracle** (`664/664` `AL_PLAYING`, `0` drops) so no sound regression can ever ship again.

---

## 2. The V3.5.0 Refinement Audit (`-54.1%` Mixins, `-44.9%` JAR Size)

Before starting V4, every single mixin and helper from V3 (`135` mixins, `67` helpers, `406 KiB` JAR) underwent a line-by-line code review and domain-matched on/off ablation. **`73` mixins (`54.1%`) and `31` helpers were deleted** (`406 KiB → 224 KiB` JAR):

| Category Removed in `3.5.0` | Why It Was Cut |
|---|---|
| **All 5 V3 Lighting Mixins** | Net-negative performance: removing them made light reads **`28.3%` faster** than `3.0.1` due to hash-collision misses on direct-mapped snapshot tables (lesson directly applied in V4's [`lighting.propagation_fast_path`](Opt-Server-World-AI-and-Lighting#lightingpropagation_fast_path), which preserves vanilla's flat `Long2ObjectOpenHashMap`). |
| **All Remaining Audio Mixins** | Zero meaningful CPU gain (`< 0.3%` audio CPU) vs. unacceptable sound-parity risk. |
| **Unsafe Object / Glyph / Armor-Stand / VRAM Pools** (`V4b`, `R3`, `R6`, `R7`, `G6`, `C2`, `R14`) | Added synchronization/lifecycle overhead, risked stale references or GC Old-gen promotion, or failed to show measurable in-game wins. |
| **Defeated 3-Deep Vulkan Pipelining (`V7`)** | Added frame-queue complexity without improving live frame pacing under RenderPearl's synchronization model. |
| **Dead & Obsolete Mixins (`G5`, `V9`, `L4`)** | Shadowed by companion mods or superseded by Minecraft 26.4 changes. *(And in V4 M1, `3.5.0`'s `SodiumQuadParticleRenderFastMixin` was also discovered to be 100% dead under Sodium's `@Inject(HEAD)` and replaced with [`compat.sodium.quad_particle_batch`](Opt-Entities-and-Particles#compatsodiumquad_particle_batch).)* |
| **Parity-Risking World / GUI / Network Mixins (`W1`, `W4`–`W9`, `W11a`, `W12`, `R15`, `R16a–e`)** | Either risked subtle vanilla behavior drift or gave noise-level deltas not worth the maintenance surface. |

---

## 3. All `11` Retired V4 Prototypes (`RFC-007` through `RFC-041`)

During V4 development (Milestones `M1`–`M6`), every optimization candidate had to pass offline parity (`S0`), live JFR/MethodTiming screening (`S1`), and paired Leave-One-Out (`LOO`) ablations on top of the full 17-mod stack. **11 prototypes failed empirical verification** and had every line of code, mixin, helper, bridge, access widener, and test completely deleted before release:

| RFC | Prototype Feature ID | Milestone | Domain | Original Goal | Exact Measured Reason for Retirement |
|---|---|---|---|---|---|
| **`RFC-007`** | `particle.extract_and_frustum` | `M1` | `D6` Entities & Particles | Fast `LOOKAT_XYZ` extract in `SingleQuadParticle.extract`, inline `lastLayer` dispatch, and hoisted 6-plane frustum check in `QuadParticleGroup`. | Paired `n = 3` LOO on `W3_particles_active` proved **`-1.29%` `REG_99`** (`1,906.39 → 1,881.79 FPS`, 95% KJ CI `[-2.31%, -0.29%]`, `-3.0%` 1% low): `3.5.0`'s `SingleQuadParticleFastMixin` had already eliminated `Quaternionf` allocations and the extra wrapper hooks added overhead. |
| **`RFC-010`** | `entity.model_part_children_array` | `M2` | `D6` Entities & Particles | Cache `ModelPart.children.values()` as a flat `ModelPart[]` array to eliminate `ValuesCollection.iterator` (`431.4 MiB/trial` in `W2_entities`). | Cut `W2_entities` allocs `-79.4 MiB/s` (`-20.1%`), **but `@WrapMethod` trampoline on recursive `ModelPart.render` broke HotSpot C2 recursive inlining**: disabling it in LOO **gained `+4.43%` FPS** on `W1_draw` (`n = 3`) and **`+7.31%` FPS** on `W2_entities` (`n = 2`). |
| **`RFC-011`** | `entity.shadow_zero_alloc` | `M2` | `D6` Entities & Particles | Reuse two Render-thread `MutableBlockPos` + last-chunk cache in `EntityRenderer.extractShadow` / `extractShadowPiece` (`509.2 MiB` `W2`, `364.2 MiB` `W1`). | Cut `extractShadowPiece` JFR allocs (`213.5 → 11.0 MiB`), but net `rAlloc` stayed flat (`325.6` vs. `326.1 MiB/s`) and `@WrapMethod` hurt C2 inlining: disabling it in LOO **gained `+3.53%` FPS / `+12.0%` 1% low** on `W1_draw` (`n = 3`) and **`+3.51%` FPS** on `W2_entities` (`n = 2`). |
| **`RFC-016`** | `meshing.visibility_set_bitmask` | `M3` | `D5` Meshing & Culling | Replace `VisibilitySet`'s `BitSet(36)` with a 36-bit `long` bitmask to eliminate `BitSet.expandTo` (`10.66M` calls/3s). | Regressed `ChunkBuilderMeshingTask.execute` in **5/5 paired LOO trials** on `W6_mesh_r5` (**`+3.18%`** initial `1,142.05 → 1,178.40 µs/sec`; **`+8.12%`** confirm `997.50 → 1,078.47 µs/sec`): once `RFC-020` eliminated per-step `VisibilitySet.set` calls during DFS, growing `VisibilitySet` from `16 B → 24 B` hurt cache locality more than it saved. |
| **`RFC-021`** | `compat.sodium.model_sprite_cache` | `M3` | `D5` Meshing & Culling | Cache epoch-invalidated `BlockStateModel` reference on `BlockStateBase` + animated-sprite guard on Sodium `BlockRenderer.bufferQuad`. | Regressed both `ChunkBuilderMeshingTask.execute` (**`+5.75%`** slower: `1,104.87 → 1,168.40 µs/sec`) and live FPS (**`-10.0%`**: `1,957 → 1,761 FPS`) across 5 LOO trials because adding a cached reference field to FerriteCore-compacted `BlockState` hurt L1/L2 cache locality across the entire meshing loop. |
| **`RFC-023`** | `ai.scoreboard_pushable_fast` | `M4` | `D10` World & AI | Fast-path empty `Scoreboard.getPlayersTeam`, `EntitySelector.pushableBy`, and per-tick `isPushable` caching on top of Lithium. | Measured **`+0.07%` MSPT NOISE** (`13.72 → 13.71 ms`, exact `0.00 ms` p95 delta) in LOO on `W8_entities_srv` (`LivingEntity.pushEntities` `3.70 → 3.75 µs`). Empty scoreboard lookups already exit in ~2 ns, while 4 mixins + per-entity fields added risk for zero gain. |
| **`RFC-027`** | `lighting.fifo_ring_buffer` | `M4` | `D10` World & Lighting | Subclass FastUtil `LongArrayFIFOQueue` in `LightEngine` as a bounded power-of-2 ring buffer to avoid `reduce()` shrinking back to 4 (`232.6 MiB` `W10`). | Regressed `W10_lighting` Light Update twice in LOO (**`-0.84%`** at `4096`: `668.9 → 674.5 ms`; **`-1.82%`** at `1024`: `676.1 → 688.4 ms`; MSPT **`-2.2%` to `-2.6%`** worse) because subclassing `LongArrayFIFOQueue` broke HotSpot C2 monomorphic devirtualization in `LightEngine`. |
| **`RFC-029`** | `server.chunk_task_single_fast` | `M4` | `D9` Server Tick | Store single `Runnable` inline in `ChunkTaskPriorityQueue` and bypass `Stream`/`CompletableFuture.allOf` in `ChunkTaskDispatcher`. | Measured **`-1.66%` `REG_99`** on `W11_worldgen` (`14.73 → 14.97 ms/chunk`, 95% KJ CI `[-2.34%, -0.98%]`), `-0.60%` NOISE on `W8_entities_srv`, and `+0.23%` NOISE on `W10_lighting`, while injecting `4.89%` `List.of(Object)` allocations and polymorphic queue checks. |
| **`RFC-032`** | `worldgen.linear_palette_mru` | `M5` | `D11` Worldgen | Cache last-seen `(lastValue, lastId)` MRU slot in `LinearPalette.idFor` (`25.56M` calls/3s, `2.44%` self CPU). | Measured **`+0.14%` NOISE** on `W11_worldgen` (`13.907 → 13.887 ms/chunk`, CI `[-0.74%, +1.02%]`), with Overworld **`-0.55%` slower** (`3,745 → 3,766 ms`) and GC `+2.9 ms` due to G1GC reference write barriers on MRU misses. |
| **`RFC-039`** | `assets.model_bakery_fast` | `M5` | `D1` Boot & Assets | Worker-local scratch in `FaceBakery.bakeQuad`, flat `ConcurrentHashMap` in `ModelBakery$InternerImpl`, and single-pass `ItemModelGenerator.isTransparent`. | Measured **`0.00%` NOISE** on `W12_startup_reload` (`716.68 → 716.65 ms`), **`-3.3%` warm-reload (`r1`) regression** (`657 → 679 ms`), and **`+12.0%` worker CPU**: `Vector3f.hashCode()` collides heavily on axis-aligned coordinates without implementing `Comparable`, causing `ConcurrentHashMap` `TreeBin` + `transfer()` contention across 24 threads. |
| **`RFC-041`** | `lighting.chunk_column_storage` | `M6` | `D10` World & Lighting | Replace flat `Long2ObjectOpenHashMap` with chunk-column `LightColumn` storage to eliminate `swapSectionMap()` `clone()` allocs (`641 MiB` `W7`, `152 MiB` `W10`). | Passed S0 JMH (`17.77×` / `-94.1%` allocs on `swapSectionMap`, `2.75×` vertical cached `getLayer`) and cut `W7_flight` total allocs `-373.6 MiB` (`-7.2%`), **but failed S1 in-game verification**: `W10_lighting` Light Update regressed **`-0.64%` NOISE** (`696.34 → 700.80 ms`) and MSPT regressed **`-5.5%`** (`11.246 → 11.868 ms`) from extra object indirection on uncached sky lookups (`7 → 14` JFR samples), while `W7_flight` showed `+0.10%` FPS NOISE (`1,929.66 → 1,931.58`) and zero GC pause win (`148.7 → 152.3 ms`). |

---

## 4. All `5` Retired V5 Prototypes (`V5-RFC-004` through `V5-RFC-014`)

During V5 development (Milestones `M1`–`M5`), every prototype was validated millisecond-first on both `Tier-H ZGC` and `Tier-L ZGC/G1` against strict kill criteria. **5 prototypes failed empirical verification** and had every line of code, mixin, bridge, and test completely deleted before release:

| RFC | Prototype Feature ID | Milestone | Domain | Original Goal | Exact Measured Reason for Retirement |
|---|---|---|---|---|---|
| **`V5-RFC-004`** | `world.primitive_chunk_index` | `M2` | `D10` World & Chunks | Replace reference-keyed chunk lookup maps with a primitive `long[]` open-addressed index under ZGC (`8 B` references, no compressed oops). | Measured zero statistically meaningful MSPT or allocation gain on top of Lithium + V4's `8×8` spatial chunk cache (`server.chunk_cache_spatial`); extra synchronization surface was not justified. |
| **`V5-RFC-006`** | `render.sodium_cull_tree_pool` | `M2` | `D5` Meshing & Culling | Pool intermediate section culling queue/tree arrays inside Sodium `0.9.4` async occlusion culling. | Paired `Tier-H` and `Tier-L` trials showed noise-level frame-time deltas on top of Sodium `0.9.4`'s existing async occlusion worker; deleted to avoid fragile companion coupling. |
| **`V5-RFC-009`** | `vulkan.dead_clears_and_load_store_ops` | `M4` | `D3` Vulkan Backend | Strip redundant `VK_ATTACHMENT_LOAD_OP_CLEAR` and `STORE_OP_STORE` on transient RenderPearl render targets for iGPU bandwidth savings. | Live RenderPearl `26.4.1` pass audits and `Tier-L` Intel iGPU measurements confirmed Mojang's `26.4.1` frame graph already skips dead clears on the primary hot passes; net zero frame-time gain (`+0.0%`). |
| **`V5-RFC-010`** | `boot.vulkan_pipeline_and_spirv_cache` | `M4` | `D1` Boot & Assets | Persist serialized `VkPipelineCache` and compiled SPIR-V blobs across restarts to cut cold-boot hitches. | NVIDIA and Intel Vulkan drivers already maintain persistent OS-level shader/pipeline caches; extra disk hashing and I/O added overhead on `W12_startup_reload` without reducing cold-boot time. |
| **`V5-RFC-014`** | `render.entity_static_pose_mesh_cache` | `M5` | `D6` Entities | Cache transformed CPU vertex blocks keyed by quantized entity `ModelPart` pose angles to skip `ModelPart.compile` math. | Despite hitting ~45% of submits, regressed `Tier-H W2_entities` by **`+1.97%`** (`1.7589 → 1.7935 ms`, `P99 +7.7%`) and `Tier-L` `+0.07%` (`P99 +8.0%`): JFR proved CPU vertex replay (`9.62%`) + pose hashing (`4.18%`) + `@WrapOperation` bridge (`3.50%`) exceeded matrix-math savings due to the `~11 MB/frame` `BufferBuilder` memory bandwidth wall—directly motivating hardware GPU instancing ([`render.entity_gpu_part_instancing`](Opt-Entities-and-Particles#renderentity_gpu_part_instancing), `V5-RFC-015`). |

---

## 5. Key JVM & Minecraft Engineering Takeaways

These 16 retirements across V4 and V5 surfaced repeatable engineering lessons that now guide every IJWFPS change:
1. **Never grow FerriteCore-compacted objects (`RFC-021`, `RFC-016`):** Adding even 4–8 bytes to `BlockState` or `VisibilitySet` hurts L1/L2 cache density far more than the virtual call it avoids. Store metadata on low-cardinality types (`BlockBehaviour`, ~1,100 instances) or external ID-indexed arrays.
2. **Beware breaking C2 monomorphic devirtualization or recursive inlining (`RFC-010`, `RFC-011`, `RFC-027`):** Subclassing a hot FastUtil container (`LongArrayFIFOQueue`) or putting `@WrapMethod` trampolines onto recursive/tiny methods (`ModelPart.render`, `extractShadow`) can turn a winning micro-optimization into a `-3%` to `-7%` net FPS loss. V5 enforces an automated `< 325 B` HotSpot `FreqInlineSize` bytecode check in CI on all hot V5 methods.
3. **Beware GC write barriers & CPU bandwidth walls (`RFC-032`, `V5-RFC-014`):** Caching object references in tight loops incurs GC barriers on misses, and CPU-side vertex caching (`V5-RFC-014`) still pays the `~11 MB/frame` vertex copy bandwidth wall; only moving transforms to the GPU via `64 B/instance` hardware instancing (`V5-RFC-015`) breaks that wall.
4. **Always validate JMH and micro-benchmarks in live paired runs (`RFC-041`, `V5-RFC-009`, `V5-RFC-010`):** A `17.77×` JMH win (`RFC-041`) still lost `-5.5%` MSPT in live Minecraft due to pointer chasing on uncached reads. Only live paired multi-tier ablations decide what ships.

---

## Related Pages
- [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) — The 5-layer parity suite that enforces these gates
- [Benchmarks & Methodology](Benchmarks-and-Methodology) — How Kalibera-Jones CIs and LOO ablations are run
- [Changelog & Version History](Changelog-and-Version-History) — Summary of every IJWFPS release
