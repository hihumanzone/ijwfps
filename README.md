<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Logo" width="160" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong> built for <strong>strict 1:1 vanilla parity</strong> — both standalone and alongside modern optimization stacks.
</p>

---

## Overview

**I Just Want FPS (`IJWFPS`)** accelerates Minecraft without altering visuals, game mechanics, or redstone/worldgen behavior. Instead of duplicating work already solved by mods like `Sodium` or `Lithium`, `IJWFPS` profiles and eliminates real CPU/GPU submission, particle, chunk-meshing worker, Vulkan backend, worldgen noise, and server-tick allocation bottlenecks that remain even when a full optimization stack is installed.

## Key Features

- **Zero Setup:** Drop the release `.jar` into your `mods/` folder — no configuration files or extra dependencies required.
- **1:1 Vanilla Parity:** Bit-exact noise/math fast paths (`Perlin`, `SmearedPerlin`, `Xoroshiro128++`), identical entity/particle/fluid behavior, and preserved rendering across Overworld, Nether, and End.
- **RenderPearl / Vulkan & Client Hotspots (`mixin/vulkan/`, `mixin/render/`, `mixin/audio/`):**
  - Lock-free `FramebufferInvalidationBus`, scissor tracking fixes, pooled Vulkan staging buffers, synchronized mapped GPU buffer refcounts, and zero-`CallbackInfo` command encoder/render pass deduplication.
  - Per-`ClientLevel` monotonic light-epoch cache for `Particle.getLightCoords`, scratch quaternion particle rotation, reusable thread-local `SDL_Event` pooling, cached `ModelPart$Cube[]` traversal, and lock-free thread-local `VertexSerializerRegistry` lookup caching.
- **Sodium, Iris & MoreCulling Interop (`mixin/compat/sodium/`, `mixin/compat/iris/`, `mixin/compat/moreculling/`, `mixin/compat/ixeris/`):**
  - **Iris Zero-Shader Bypass:** Removes MixinExtras `@WrapMethod` dispatch overhead across draw calls whenever Iris shaders are inactive, falling back seamlessly when any shader pack is enabled.
  - **Direct `ByteBufferBuilder` & Cached `MemoryStack`:** Eliminates per-entity/per-glyph/per-particle `MemoryStack.stackPush()` `ThreadLocal` lookups and staging copies when Sodium is active.
  - **Fast Chunk Section & Biome Slices:** Zero-copy uniform section snapshots (`IjwfpsUniformContainer`), tight blend-radius sub-box biome unpacking, Y-slice color cache reuse, and fast `MoreCulling` shape-pair caching.
- **Lighting, Worldgen & Server Tick (`mixin/lighting/`, `mixin/worldgen/`, `mixin/world/`):**
  - Primitive `DirectChunkCache` & `DirectSectionCache`, `SmearedPerlin` & `Climate$RTree` fast lookups, `Aquifer` state reuse, no-op neighbor-update skip in `CollectingNeighborUpdater`, and epoch-cached stationary `ItemEntity` block collision checks.

## Installation

1. Install **Fabric Loader** for your Minecraft version (check [Releases](https://github.com/hihumanzone/ijwfps/releases) for supported version requirements).
2. Download the `ijwfps-*.jar` matching your Minecraft version from [Releases](https://github.com/hihumanzone/ijwfps/releases) and place it in your `.minecraft/mods/` folder.
3. *(Optional)* Pair with the **Recommended Companion Stack** below for maximum performance.

## Compatibility & Recommended Stack

- **Recommended performance stack:** `Fabric API`, `Sodium`, `Better Block Entities`, `Lithium`, `ModernFix`, and optional `Cull Leaves` *(note: `Cull Leaves` thins interior foliage slightly — omit it if you want 100% vanilla leaf geometry)*.
- **Additional compatible mods:** `FerriteCore`, `Iris` *(shaders OFF and ON)*, `Sodium Extra`, `Reese's Sodium Options`, `Dynamic FPS`, `ImmediatelyFast`, `MoreCulling`, `EntityCulling`, `BadOptimizations`, `Ixeris`, `ScalableLux`, `C2ME`, and `VMP`.
  - Redundant mixins (e.g., `LevelChunkTicksLazyMixin` when `Lithium` is installed, lighting mixins when `ScalableLux` is installed, or integration-specific hooks) are disabled automatically by [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java).
- **Declared incompatible (`breaks` in `fabric.mod.json`):** `Moonrise` (`moonrise`) and `Particle Core` (`particle_core`).

---

## Measured Benchmarks

**Best Stack configuration tested:** `Fabric API` + `Sodium` + `Better Block Entities` + `Lithium` + `ModernFix` + `Cull Leaves`.

| Configuration | Vista (Terrain) | Courtyard (Dense Base) | Villager Entities | Piston Redstone | Mean MSPT | Render Alloc |
|---|---:|---:|---:|---:|---:|---:|
| **Vanilla** *(Fabric API baseline)* | `1,902.0` FPS | `435.4` FPS | `927.1` FPS | `1,717.4` FPS | `4.22 ms` | `493.3 MB/s` |
| **Best Stack (`- IJWFPS`)** | `2,141.7` FPS | `717.5` FPS | `1,048.7` FPS | `2,163.0` FPS | `3.37 ms` | `249.4 MB/s` |
| **Best Stack (`+ IJWFPS`)** | **`2,161.9` FPS** (`+0.9%`) | **`875.5` FPS** (**`+22.0%`** / **`2.01x`** Vanilla) | **`1,232.2` FPS** (**`+17.5%`**) | **`2,302.3` FPS** (**`+6.4%`**) | **`3.32 ms`** | **`248.6 MB/s`** |

- **Percentages in the bottom row** show `IJWFPS`'s gain on top of the already-optimized **Best Stack** (`- IJWFPS` -> `+ IJWFPS`); **Courtyard** reaches **`2.01x`** Vanilla FPS overall (`435.4` -> `875.5` FPS).
- **Test Setup:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (`1280x720`, VSync OFF, FPS cap `260`, Render/Simulation Distance `12`, factory defaults, isolated cold-start trials with pinned Spectator camera and warm-up discarded). Full multi-mod ablation data is archived in [`benchmarks/ablation_v1/FINAL_REPORT.md`](benchmarks/ablation_v1/FINAL_REPORT.md).

---

## Building from Source

```powershell
.\gradlew.bat test build
```

Built JARs are written to `build/libs/`, and `./gradlew.bat test` runs `26` JUnit parity checks across noise, rotation math, chunk bit slicing, descriptor/framebuffer caches, and block update skipping.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).
