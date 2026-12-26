# Changelog & Version History

Complete release history for **I Just Want FPS (`IJWFPS`)**, mirroring [`CHANGELOG.md`](https://github.com/hihumanzone/ijwfps/blob/main/CHANGELOG.md). Download release JARs on [GitHub Releases](https://github.com/hihumanzone/ijwfps/releases).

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
