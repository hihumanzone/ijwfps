# Changelog & Version History

Complete release history for **I Just Want FPS (`IJWFPS`)**, mirroring [`CHANGELOG.md`](https://github.com/hihumanzone/ijwfps/blob/main/CHANGELOG.md). Download release JARs on [GitHub Releases](https://github.com/hihumanzone/ijwfps/releases).

---

## `5.0.0+mc26.4.1` — 2026-12-30

- **Engine-Level V5 Architecture (`80` features / `188` mixins; `74` active on 17-companion-mod stack):** Adds `10` empirically proven engine-level optimizations across `M1`–`M5` (`1` Vulkan GLSL vertex shader, `318` main Java files), engineered and validated on Minecraft `26.4.1`'s official `ZGC` runtime (Compact Object Headers, `AlwaysPreTouch`, String Deduplication), legacy `G1GC`, and the genuine `OpenGL` (`GlBackend`) fallback.
- **Hardware GPU Part Instancing & Entity CPU Fast Path (`M5` — `V5-RFC-015`, `V5-RFC-013`):** Introduces RenderPearl dual-binding `VertexFormat` hardware instancing (`24 B/vert` `StaticPartMeshAtlas` + `64 B/inst` transient ring + `entity_instanced.vsh`) with an `OnDiskCrashSentinel`, `SwitchPoint` kill switch, and automatic fallback for OpenGL, active Iris shaderpacks, custom entity core shaders, and custom `VertexConsumer`s, paired with a C2-inlined cuboid/normal/sprite fast path—cutting `W2_entities` frame time by **`-58.5%`** vs. the 17-mod stack (**`-24.0%`** vs. `4.0.0` on `Tier-H`, **`-8.1%`** on `Tier-L ZGC`, **`-8.9%`** on `Tier-L G1`) and cutting GPU busy time by `~21%`.
- **Two-Pass Glowing Text Un-Interleaving & Retained Sign Geometry (`M3` — `V5-RFC-007`, `V5-RFC-008`):** Un-interleaves `NORMAL` and `POLYGON_OFFSET` text passes so `RFC-040` zero-copy staging stays engaged, and caches local-space sign glyph quads with strict font/atlas/level/reload invalidation—cutting `W4_text_f3` frame time by **`-75.3%`** vs. the 17-mod stack (**`-30.0%`** vs. `4.0.0` on `Tier-H`, **`-45.3%`** / **`-96%` hitches** on `Tier-L ZGC`).
- **Low-Core Thread & Power-QoS Arbitration (`M1` — `V5-RFC-001`, `V5-RFC-002`):** Fixes vanilla's `availableProcessors() > 4` worker clamp, enforces strict Render > Server > Worker thread priorities with Windows EcoQoS (`SetThreadInformation`), prioritizes Sodium async occlusion over meshing workers, and paces stationary `EntityCulling` scans on `<= 6` cores—driving `-28%` to `-61%` P99 latency drops and `-70%` to `-100%` hitch reductions on 4-core iGPU systems.
- **Incremental `O(Δ)` Copy-on-Write Paged Light Storage & Primitive Entity Sort (`M2` — `V5-RFC-003`, `V5-RFC-005`):** Replaces full lighting section-map clones on `swapSectionMap()` with `4×4×4` CoW pages (JCStress concurrency verified) and replaces boxed ZGC reference arrays in `EntityDistanceSort` with primitive index sorting.
- **Parallel Mipmap/Atlas Reload & Zero-Wire Singleplayer Chunk Loopback (`M4` — `V5-RFC-011`, `V5-RFC-012`):** Parallelizes `SpriteLoader` mipmaps with single-buffer direct Vulkan atlas uploads (**`-19.0%`** live `F3+T` reload time on `Tier-L`, `1,235 → 999.8 ms`) and bypasses singleplayer `LocalChannel` chunk/light wire serialization via immutable section snapshots.
- **Rigorous Evidence-First Validation:** Retired `5` non-beneficial or regressive prototypes (`V5-RFC-004`, `V5-RFC-006`, `V5-RFC-009`, `V5-RFC-010`, `V5-RFC-014`). Verified with `107/107` JUnit/`jqwik`/JOL/bytecode-size/finality/wiki tests, `0` SpotBugs findings, 24-run Resolution-IV Folded Plackett–Burman interaction screen (`0` negative interactions), dual-GC (`ZGC` + `G1`) + genuine `OpenGL` fallback + `DXGI Present` + `OIT` + Vanilla-only compatibility, 7-layer differential parity (`Class-B` draw-stream exact, `0` Vulkan SyncVal hazards, `100%` `AL_PLAYING` audio oracle, 4-scene fog suite), `10×` cold load/reload torture (`20/20` reloads, `0` crash sentinels), and a **2-hour continuous `Tier-L ZGC` orbit soak** (`140.4 FPS`, flat steady-state memory, `0` handle/thread leaks).

---

## `4.0.0+mc26.4.1` — 2026-12-26

- **Minecraft `26.4.1` Support & Modular V4 Architecture (`70` features / `155` mixins; `64` active on full 17-mod stack):** Re-architected into cleanly separated `core/`, `bridge/`, `registry/`, and domain-grouped `mixin/` packages with zero-config auto-conflict resolution, per-feature companion mod version-range guards (`supportedModRanges`), Lithium-style `custom."ijwfps:overrides"` support in `fabric.mod.json` for mod authors, and bytecode-verified release hygiene (`0` test hooks in production JARs).
- **Zero-Copy Vulkan Vertex Staging (`M6`):** Added direct persistent writes from `ByteBufferBuilder` into a dedicated `HOST_CACHED` Vulkan staging pool (`render.staged_direct_write`), keeping vanilla Write-Combined fallback separate with 2-frame pool hysteresis, exponential interleave backoff, and runtime circuit breaker—eliminating per-frame CPU-to-staging `memCopy` passes (`+60.4%` entity FPS, `+46.1%` base draw FPS vs. 16-mod companion stack).
- **Text, HUD, GUI, Item, Weather & Particle Batching (`M1`):** Direct native vertex writers for `BakedSheetGlyph`, `Font`, `TextFeatureRenderer`, and `GuiRenderer`, pooled frame-scoped `PoseStack.Pose`/`Matrix4f` slabs, reusable glyph visitors, batched `ItemFeatureRenderer`, column-cached `WeatherEffectRenderer`, and direct `QuadParticleBatchEmitter` (`+131.3%` dense text/F3 FPS, `+52.8%` active particle FPS, `+47.8%` GUI/tooltip FPS, `-67%` render allocations).
- **Entity Rendering & Sodium/FRAPI Interop (`M2`):** `O(1)` lazy `EntityRenderer` lookup under `ModernFix`/`BadOptimizations`, primitive shared-flag mirrors, zero-axis-specialized `VarHandle` ZYX rotations (`2×` faster), pure-vanilla `BlockStateModel` fast path eliminating `MutableMeshImpl` allocations (`-100%`), and three-axis cardinal normal caching for Sodium multi-quad emission.
- **Terrain Meshing & Culling Seam (`M3`):** Cached block-state render-shape and tag dispatch without growing `BlockState`, unrolled contiguous-word `PalettedContainer` sub-box unpacking, fast Sodium quad metadata & atlas lookup, and zero-alloc `DirectionalVisGraph` solving (`3.97×` faster, fixing Sodium's dead early-exit mask)—cutting `ChunkBuilderMeshingTask.execute` latency by `-29.3%` (`+41.5%` section meshing throughput).
- **Server Entity AI, Pathfinder, Lighting, Spatial Chunk Cache & Direct NBT (`M4`):** Single-pass minimum scan in `NearestItemSensor`, Schwartzian sorting in `NearestLivingEntitySensor`, 32-bit bitmask `WalkNodeEvaluator` path-type sets, idle-entity block-effect bypass, direct border/interior lighting propagation, zero-alloc `ServerLevel` spatial chunk cache, and direct chunk palette/biome NBT serialization (`-18.4%` server entity MSPT, `-4.7%` light updates, `-13.3%` paletted reads).
- **Worldgen & Asset Reload Fast Paths (`M5`):** 12-cell `NoiseBasedAquifer` column cache, pooled `DensityBuffer` scratch arrays, contiguous `long[]` `Climate.RTree` SoA with bitmask fiddle math, compiled/fused `SurfaceRules` evaluators, lazy `FontSet.glyphsByWidth` deferral preserving `ModernFix` `LazyGlyphProvider` across reload `prepare`/`apply`, and fast texture mipmap coverage, `solidify`, and `NativeImage.copyRect` (`-12.5%` worldgen `ms/chunk`, `-20.7%` reload allocations, `-23.3%` reload worker CPU).
- **Strict Evidence-First Discipline & Parity Verification:** Retired `11` non-beneficial or regressive prototypes across M1–M6 (`RFC-007`, `RFC-010`, `RFC-011`, `RFC-016`, `RFC-021`, `RFC-023`, `RFC-027`, `RFC-029`, `RFC-032`, `RFC-039`, `RFC-041`). Verified with `71/71` JUnit 5 + `jqwik` tests, exact 3-way Overworld/Nether/End worldgen `SHA-256`, Golden Frames + NVIDIA FLIP 1.7 (`0` differing pixels on text/HUD), LunarG Vulkan SyncVal (`0` sync hazards), Audio Differential Oracle (`0` drops), and Vanilla-only stability checks.

---

## `3.5.0+mc26.4` — 2026-12-18

- **Comprehensive V3 audit & refinement (`-54.1%` mixins, `-44.9%` JAR size):** Conducted a line-by-line code audit and domain-matched per-optimization ablation across all `135` mixins and `67` helpers; removed `73` mixins and `31` helpers that gave no measurable benefit, regressed performance, or risked vanilla parity (`406 KiB → 224 KiB` JAR).
- **Removed regressive & parity-risking optimizations:** Removed all `5` net-negative lighting mixins (`-28.3%` faster light reads vs. `3.0.1`), all remaining audio mixins (restoring 100% vanilla audio), unsafe object/glyph/armor-stand/VRAM pools (`V4b`, `R3`, `R6`, `R7`, `G6`, `C2`, `R14`), defeated 3-deep pipelining (`V7`), dead/obsolete mixins (`G5`, `V9`, `L4`), and parity-risking world/GUI/network mixins (`W1`, `W4`–`W9`, `W11a`, `W12`, `R15`, `R16a–e`).
- **Fixed Vulkan, native lifecycle & concurrency bugs:** Deferred framebuffer/scratch teardown until after `VulkanQueue.waitIdle()`, fixed Vulkan Sync2 barrier masks (`DRAW_INDIRECT`, `TRANSFER_WRITE`, post-blit WAR) and `VK_IMAGE_LAYOUT_GENERAL`, stripped diagnostic GPU checkpoints before `vkCreateDevice`, rewrote `IjwfpsSmallTagMap` (`48 B → 32 B/instance`) fixing `Map` view/`shallowCopy` bugs, fixed off-thread `biomeBlendRadius` and `ThreadLocal` worker-thread leaks, upgraded `SodiumVertexSerializerCacheMixin` to a 16-slot direct-mapped cache, and replaced heavy `@Overwrite`s with minimal `@Redirect`/`@Inject`/`@WrapMethod` hooks.

---

## `3.0.1+mc26.4` — 2026-12-16

- **Fixed random missing sounds & silent in-game music:** Sounds were randomly dropped when uncached sound buffers or audio streams loaded asynchronously across a tick boundary. Pooled OpenAL channels were reset with `alSourceStop` into `AL_STOPPED` (`4116`) instead of `AL_INITIAL` (`4113`), causing `ChannelAccess.scheduleTick()` to release and null handles before playback began. Removed OpenAL `Channel` source pooling (`LibraryChannelPoolMixin`, `IjwfpsChannelPoolAccess`).

---

## `3.0.0+mc26.4` — 2026-12-16

- RenderPearl Vulkan command submission pipelining, semaphore optimization, `FrameGraphBuilder` pooling, Iris zero-shader bypass, Sodium meshing/section array pooling, 8×8 structural-sharing lighting snapshots, worldgen/bit-storage optimizations, and tick/entity allocation reductions.

---

## `2.0.0+mc26.4` — 2026-12-14

- Initial public Fabric optimization release for Minecraft `26.4` with strict 1:1 vanilla parity.
