# Vanilla Parity & Safety

**1:1 vanilla parity is a hard requirement of IJWFPS.** No optimization ships if it alters gameplay mechanics, RNG outcomes, chunk terrain/lighting, audio playback, or rendered pixels—regardless of how much FPS it promises.

Every release of IJWFPS is verified through a **5-layer differential parity suite** and hardened with runtime safety invariants so that unexpected mod interactions, GPU driver limits, or Minecraft updates fail safe back to vanilla instead of crashing or silently corrupting state.

---

## 1. The 5-Layer Differential Parity Suite (`4.0.0+mc26.4.1`)

All results below come from the final Phase 5 release verification of `4.0.0+mc26.4.1` (see [Benchmarks & Methodology](Benchmarks-and-Methodology) for hardware and test-environment details).

| Parity Layer | Scope & Tooling | Final `4.0.0+mc26.4.1` Result |
|---|---|---|
| **Layer 1: Offline Unit, Property-Based & Layout Suite** | JUnit 5 + `jqwik` property-based tests (up to `10,000` randomized tries per property), OpenJDK **JOL** object layout checks, SpotBugs, Spotless, `:validateAccessWidener`, and release JAR bytecode hygiene audit | **`71 / 71` tests PASSED** (plus `WikiSyncHygieneTest`), `0` SpotBugs findings, `0` bench hooks in release JAR, `0` personal data leaks |
| **Layer 2: 3-Dimension Worldgen & Save/Reload `SHA-256`** | Deterministic single-threaded (`-Dmax.bg.threads=1`) generation + save + reload of Overworld, Nether, and End chunk block states, biomes, heightmaps, and light arrays comparing `STACK_NO_IJW`, `STACK_350`, and `STACK_V4` | **PASS — Exact 3-way bit-for-bit `SHA-256` match:** `31e5ae67640ac87868bf9e4d11149b05b3d40e351a3bcafc6005b1c31862c5ff` |
| **Layer 3A: Golden Frames + NVIDIA FLIP 1.7** | Deterministic fixed-camera pixel capture (`1280×720`) comparing `STACK_NO_IJW` vs. `STACK_V4` across dense glowing text (`W4`), base terrain/draw (`W1`), and dense entities (`W2`) | **ALL 3 PASS** — `golden_w4_text.png`: **`0` differing pixels (`0.000000` FLIP)** across ~6,400 outlined characters; `golden_w1_draw.png`: `flipMean = 0.000303` (`99.75%` exact `0`); `golden_w2_entities.png`: `flipMean = 0.001084` (`99.66%` exact `0`) |
| **Layer 3B: LunarG Vulkan SyncVal** | Full Vulkan Synchronization Validation (`validate_sync=true`, `syncval_full_validation=true`) across rendering, `RFC-040` direct staging, scoped barriers, surface blit, and live reloads | **PASS — `0` errors, `0` warnings, `0` sync hazards** |
| **Layer 4: Audio Differential Oracle** | Captures every requested sound vs. every OpenAL `AL_PLAYING` source across combat, eating, block breaking, water entry/exit, and background music | **PASS — `664 / 664` `AL_PLAYING`, `0` drops, `0` OpenAL errors** |
| **Layer 5A/5B: Lifecycle, Overrides & Vanilla-Only Matrix** | `2×` live `F3 + T` resource reloads, mod-contract enforcement, external `ijwfps:overrides` resolution (`enabled=64 → 55`), and **True Vanilla-Only** stability (`0` companion mods across `5` tracks) | **PASS** — `0` IJWFPS `WARN`/`ERROR` lines; `5/5` Vanilla-only tracks PASSED (`poseValid=true`, `drift=0.0`) |

---

## 2. Core Engineering Safety Guarantees

### 1. Deterministic Native & Vulkan Lifecycle Teardown
- All encoder-owned native allocations (`DescriptorScratch`, `SurfaceBlitScratch`) and cached Vulkan objects (`FramebufferCache`, `FrameDescriptorCache` transient `VkBufferView`s) are destroyed **strictly after `VulkanQueue.waitIdle()`** inside `VulkanCommandEncoder.destroy()`—never while commands may still be in flight on the GPU.
- `FramebufferInvalidationBus` publishes every closed `VkImageView` from `VulkanGpuTextureView.close()` so window resizes and `F3 + T` reloads immediately evict stale `VkFramebuffer`s via `queueForDestroy` before reuse.
- Every persistent VMA mapping in `VulkanGpuBufferDirectMixin` is synchronized against `close()` and unmapped exactly once inside `destroy()` (which RenderPearl invokes only after GPU fence completion).

### 2. Runtime Circuit Breakers & Graceful Vanilla Fallbacks
- **`render.staged_direct_write` (`RFC-040`):** Probes VMA memory flags at runtime (`(flags & 14) == 14`, confirming `HOST_VISIBLE | HOST_COHERENT | HOST_CACHED`). On any GPU, driver, or non-Vulkan backend lacking coherent cached host memory, the circuit breaker permanently latches `directCircuitBroken = true`, logs once, and falls back seamlessly to [`render.staged_vertex_upload`](Opt-Core-Rendering-and-Staging#renderstaged_vertex_upload). If a frame ever exceeds staging capacity, `ByteBufferBuilderDirectWriteMixin` intercepts `resize()`, copies written bytes back to C-heap, and never calls `realloc`/`free` on a Vulkan pointer.
- **Direct Vertex Writers (`DirectVertexFormats`):** Validate native little-endian byte order, vertex strides, and every `VertexFormatElement` offset once at `<clinit>`. Any layout change or custom `VertexConsumer` subclass (`getClass() != BufferBuilder.class`) causes `ijwfps$reserveRawDirect` to return `0L`, falling back verbatim to standard vanilla `VertexConsumer` methods.
- **Layer-2 ASM Hooks (`AsmPostApplyHooks`):** Only 3 ASM `postApply` hooks exist in the entire mod (`compat.lithium.compound_tag_small_map`, `compat.sodium.entity_batch`, `compat.sodium.block_renderer_lambdas`). Every hook validates exact descriptors and logs a `WARN` without modifying bytecode if a companion mod changes shape—plus all 3 are pre-gated by strict `supportedModRanges` SemVer bounds.

### 3. Reload-Safe & Datapack-Safe Epoch Invalidation
Caches that depend on world state, textures, fonts, or tags are tied to explicit monotonic invalidation hooks rather than fixed TTLs:
- **`ClientLevelLightEpoch`** bumps on every block change, light update, chunk load/replace/unload, and biome update (invalidating both [`particle.light_cache`](Opt-Entities-and-Particles#particlelight_cache) and [`render.weather_column_cache`](Opt-Core-Rendering-and-Staging#renderweather_column_cache)).
- **`FontSet.resetTextures()`** clears [`ui.font_ascii_cache`](Opt-UI-HUD-Text-and-Fonts#uifont_ascii_cache) and [`assets.font_reload_lazy_fix`](Opt-Boot-and-Asset-Reloads#assetsfont_reload_lazy_fix) deferred lists on every `F3 + T` reload or Unicode toggle.
- **`EntityRenderDispatcher.onResourceManagerReload()`** bumps the epoch and explicitly nulls every cached `EntityType` renderer slot in [`entity.renderer_lazy_cache`](Opt-Entities-and-Particles#entityrenderer_lazy_cache).
- **`Holder$Reference.bindTags()`** bumps `BlockDispatchCache.globalTagEpoch` across datapack reloads and server switches for [`meshing.blockstate_dispatch_cache`](Opt-Terrain-Meshing-and-Culling#meshingblockstate_dispatch_cache).
- **`ServerChunkCache.clearCache()`** clears the `8×8` spatial cache in [`server.chunk_cache_spatial`](Opt-Server-World-AI-and-Lighting#serverchunk_cache_spatial).

### 4. Post-Mixin Runtime Class Inspection (`ClassValue`)
Whenever IJWFPS fast-paths a method that subclasses or companion mixins might override, it inspects the **final post-mixin runtime class hierarchy** via `java.lang.ClassValue` rather than hardcoding vanilla class names:
- [`meshing.blockstate_dispatch_cache`](Opt-Terrain-Meshing-and-Culling#meshingblockstate_dispatch_cache) detects CullLeaves, MoreCulling, and arbitrary modded `Block` overrides.
- [`particle.air_collision_fast_path`](Opt-Entities-and-Particles#particleair_collision_fast_path) delegates unconditionally to vanilla for any `Particle` subclass overriding bounding-box methods.
- [`ai.pathfinder_zero_alloc`](Opt-Server-World-AI-and-Lighting#aipathfinder_zero_alloc) delegates to vanilla for any custom `WalkNodeEvaluator` subclass overriding `getPathTypeWithinMobBB`.
- [`compat.fabric.block_model_fast_path`](Opt-Entities-and-Particles#compatfabricblock_model_fast_path) uses exact class identity checks (`SimpleModelWrapper`, plain `QuadCollection`) so any custom Fabric Renderer API model runs untouched through FRAPI.

### 5. Zero Object Bloat on Compacted Vanilla Types (JOL Verified)
Adding even one extra field to high-cardinality vanilla types like `BlockState` (compacted by `FerriteCore`) destroys L1/L2 cache density—a lesson proven empirically when `RFC-021` regressed FPS by `-10.0%` after adding a field to `BlockStateBase`.
- [`meshing.blockstate_dispatch_cache`](Opt-Terrain-Meshing-and-Culling#meshingblockstate_dispatch_cache) stores its flags on `BlockBehaviour` (~1,100 `Block` instances; **`0` bytes added to `BlockState`**).
- [`io.chunk_serialize_direct_nbt`](Opt-Serialization-NBT-and-IO#iochunk_serialize_direct_nbt) stores cached NBT tags in an external registry-ID-indexed array (**`0` bytes added to `BlockState`**).
- [`entity.shared_flags_mirror`](Opt-Entities-and-Particles#entityshared_flags_mirror) packs its `byte` mirror into existing `Entity` padding.
- [`CoreObjectLayoutTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/CoreObjectLayoutTest.java), [`M2FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M2FeaturesParityTest.java), and [`M3FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M3FeaturesParityTest.java) enforce these sizes automatically in CI via OpenJDK **JOL**.

---

## 3. Why Domains D2 (Client Main Loop) and D8 (Audio) Have `0` Active Mixins

IJWFPS intentionally maintains **`0` active mixins** in two of the 12 game domains:
- **Domain D2 (Client Main Loop & Frame Pacing):** Phase 1 profiling showed `< 0.5%` addressable CPU headroom outside RenderPearl/rendering/UI, and `Dynamic FPS` already handles background frame throttling. Touching the core client tick/frame scheduler risks input latency and frame-pacing parity bugs for negligible return.
- **Domain D8 (Audio & OpenAL Engine):** After the V3.0.1 OpenAL channel-pooling bug (documented in full on [Rejected & Retired Optimizations](Rejected-and-Retired-Optimizations)), all audio mixins were permanently removed in `3.5.0`. Profiling confirmed Minecraft's OpenAL engine consumes `< 0.3%` CPU during normal gameplay, so leaving the audio subsystem 100% vanilla guarantees zero dropped sounds, zero silent music, and zero race conditions (`664/664` `AL_PLAYING` in Layer 4).

---

## Related Pages
- [Rejected & Retired Optimizations](Rejected-and-Retired-Optimizations) — Every optimization cut in V3.0.1, V3.5.0, and V4 (with measured evidence)
- [Architecture Overview](Architecture-Overview) — Resolver DAG, risk bands, and package layout
- [Benchmarks & Methodology](Benchmarks-and-Methodology) — Full release measurements and statistical methodology
