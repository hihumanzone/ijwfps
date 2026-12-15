<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Logo" width="160" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration performance optimization mod for <strong>Minecraft 26.4</strong> (Fabric Loader <code>0.20.1+</code>, Java <code>25</code>) built for <strong>strict 1:1 vanilla parity</strong> — both standalone and alongside modern optimization stacks.
</p>

---

## Overview

**I Just Want FPS (`IJWFPS`)** accelerates Minecraft `26.4` without altering visuals, game mechanics, or redstone/worldgen behavior. Instead of duplicating work already solved by mods like `Sodium` or `Lithium`, `IJWFPS` profiles and eliminates real CPU/GPU submission, particle, chunk-meshing worker, Vulkan backend, worldgen noise, and server-tick allocation bottlenecks that remain even when a full optimization stack is installed.

## Key Features

- **Zero Setup:** Drop `ijwfps-2.0.0+mc26.4.jar` into your `mods/` folder — no configuration files or dependencies required beyond Fabric Loader `0.20.1+` and Java `25+`.
- **1:1 Vanilla Parity:** Bit-exact noise/math fast paths (`Perlin`, `SmearedPerlin`, `Xoroshiro128++`), identical entity/particle/fluid behavior, and preserved visual rendering across Overworld, Nether, and End.
- **RenderPearl / Vulkan & Client Hotspots (`mixin/vulkan/`, `mixin/render/`, `mixin/audio/`):**
  - Lock-free `FramebufferInvalidationBus`, scissor tracking fixes, pooled Vulkan staging buffers, synchronized mapped GPU buffer refcounts, and zero-`CallbackInfo` command encoder/render pass deduplication.
  - Per-`ClientLevel` monotonic light-epoch cache for `Particle.getLightCoords`, scratch quaternion particle rotation, reusable thread-local `SDL_Event` pooling, cached `ModelPart$Cube[]` traversal, and lock-free thread-local `VertexSerializerRegistry` lookup caching.
- **Sodium & Iris Interop (`mixin/compat/sodium/`, `mixin/compat/iris/`, `mixin/compat/moreculling/`, `mixin/compat/ixeris/`):**
  - **Iris Zero-Shader Bypass:** Removes MixinExtras `@WrapMethod` dispatch overhead across draw calls whenever Iris shaders are inactive, falling back seamlessly when any shader pack is enabled.
  - **Direct `ByteBufferBuilder` & Cached `MemoryStack`:** Eliminates per-entity/per-glyph/per-particle `MemoryStack.stackPush()` `ThreadLocal` lookups and staging copies when Sodium is active.
  - **Fast Chunk Section & Biome Slices:** Zero-copy uniform section snapshots (`IjwfpsUniformContainer`), tight blend-radius sub-box biome unpacking, Y-slice color cache reuse, and fast `MoreCulling` shape-pair caching.
- **Lighting, Worldgen & Server Tick (`mixin/lighting/`, `mixin/worldgen/`, `mixin/world/`):**
  - Primitive `DirectChunkCache` & `DirectSectionCache`, `SmearedPerlin` & `Climate$RTree` fast lookups, `Aquifer` state reuse, no-op neighbor-update skip in `CollectingNeighborUpdater`, and epoch-cached stationary `ItemEntity` block collision checks.

## Installation

1. Install **Fabric Loader `0.20.1+`** for **Minecraft `26.4`** (Java `25+`).
2. Download `ijwfps-2.0.0+mc26.4.jar` from [Releases](https://github.com/hihumanzone/ijwfps/releases) and place it in your `.minecraft/mods/` folder.
3. *(Optional optimal companion stack)* See **Compatibility** below.

## Mod Compatibility

- **Automatically cooperates with:** `Sodium` (`0.9.4+`), `Better Block Entities` (`1.4.1+`), `Lithium` (`0.27.0+`), `ModernFix` (`5.27.21+`), `CullLeaves` (`4.1.2+`), `FerriteCore` (`9.0.0+`), `Iris` (`1.12.4+` — both shaders OFF and ON), `Sodium Extra`, `Reese's Sodium Options`, `Dynamic FPS`, `ImmediatelyFast`, `MoreCulling`, `EntityCulling`, `BadOptimizations`, `Ixeris`, `ScalableLux`, `C2ME`, and `VMP`.
  - Redundant mixins (e.g., `LevelChunkTicksLazyMixin` when `Lithium` is installed; `lighting.*` when `ScalableLux` is installed; non-Iris/non-Sodium hooks) are gated off automatically by [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java).
- **Declared incompatible (`breaks` in `fabric.mod.json`):**
  - `Moonrise` (`moonrise`): Mixin conflict on `Climate$RTree$Node` visibility during registry loading.
  - `Particle Core` (`particle_core`): Both mods wrap `Particle.getLightCoords(F)I` at default Mixin priority `1000`.

---

## Measured Benchmarks (Minecraft 26.4)

### Methodology
- **System:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (`1280x720`, VSync OFF, Unlimited FPS cap `260`, Render/Simulation Distance `12`, default factory settings across every mod).
- **Harness:** Isolated cold-start trials (`-Xms512m -Xmx4096m`) on identical pre-generated worlds with Spectator camera pose pinned (`0.000000` block drift), warm-up discarded and tracked separately, and adaptive Student-t 95% confidence verification (`2–5` cold starts per config/scenario across **`881`** clean trials in [benchmarks/ablation_v1/FINAL_REPORT.md](benchmarks/ablation_v1/FINAL_REPORT.md)).

### 1. Stack Progression & Direct Isolation Inside the Optimal Final Stack

| Configuration | Vista (Terrain) | Courtyard (Dense Base) | Villager Entities | Piston Redstone | Mean MSPT | Render Alloc |
|---|---:|---:|---:|---:|---:|---:|
| **Vanilla + Fabric API** | `1,902.0` FPS | `435.4` FPS | `927.1` FPS | `1,717.4` FPS | `4.22 ms` | `493.3 MB/s` |
| **Vanilla + FAPI + `IJWFPS 2.0.0`** | `1,878.4` FPS | **`523.4`** (`+20.2%`) | **`1,007.6`** (`+8.7%`) | **`2,013.5`** (`+17.2%`) | `4.12 ms` | `408.6 MB/s` |
| **Vanilla + FAPI + `Sodium 0.9.4`** | `1,945.0` FPS | `557.2` (`+28.0%`) | `1,070.6` (`+15.5%`) | `2,067.0` (`+20.4%`) | `4.25 ms` | `291.7 MB/s` |
| **20-Mod Stack (`- IJWFPS`)** | `2,057.9` FPS | `544.7` FPS | `1,024.0` FPS | `1,998.2` FPS | `3.21 ms` | `397.5 MB/s` |
| **20-Mod Stack (`+ IJWFPS`)** | `2,052.7` FPS | **`645.3`** (**`+18.5%`**) | **`1,129.4`** (**`+10.3%`**) | **`2,171.4`** (**`+8.7%`**) | `3.27 ms` | `300.0 MB/s` |
| **Best Final Stack** (`FAPI+Sodium+BBE+Lithium+ModernFix+CullLeaves` **- IJWFPS**) | `2,141.7` FPS | `717.5` FPS | `1,048.7` FPS | `2,163.0` FPS | `3.37 ms` | `249.4 MB/s` |
| **Best Final Stack (`+ IJWFPS 2.0.0`)** | **`2,161.9`** FPS | **`875.5`** (**`+22.0%`** / **`2.01x` Vanilla**) | **`1,232.2`** (**`+17.5%`**) | **`2,302.3`** (**`+6.4%`**) | **`3.32 ms`** | **`248.6 MB/s`** |

### 2. Why IJWFPS Complements `Sodium` + `Better Block Entities`
Even on top of `Sodium 0.9.4` + `Better Block Entities 1.4.1` + `ModernFix` + `Lithium` + `CullLeaves`:
- Removing **`IJWFPS`** drops **`courtyard`** by **`-18.05%`** (`875.5` -> `717.5` FPS, ±3.12% CI), **`villager_entities`** by **`-14.90%`** (`1,232.2` -> `1,048.7` FPS, ±7.33% CI), and **`piston_redstone`** by **`-6.05%`** (`2,302.3` -> `2,163.0` FPS, ±2.94% CI).
- Across the 72-trial earlier v2.0 active suites (`60s+` stabilized warm-up), `IJWFPS` also boosted **`heavy_particles`** by **`+31.9%`** standalone (`279.8 -> 369.1` FPS) and **`+32.7%`** on top of the 19-mod stack (`333.7 -> 442.7` FPS).

Full `62`-configuration ablation tables comparing `28` installed and Modrinth `26.4` optimization mods are available in [`benchmarks/ablation_v1/FINAL_REPORT.md`](benchmarks/ablation_v1/FINAL_REPORT.md).

---

## Building from Source

```powershell
$env:JAVA_HOME = "<path-to-jdk-25>"
.\gradlew.bat test build
```

Built JARs are written to `build/libs/` (`ijwfps-2.0.0+mc26.4.jar`). Automated unit tests (`./gradlew.bat test`) cover `26` JUnit parity checks across noise, rotation math, chunk bit slicing, descriptor/framebuffer caches, and block update skipping.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).
