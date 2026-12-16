<p align="center">
  <img src="assets/banner.png" alt="IJWFPS Banner" width="720" />
</p>

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong> built for <strong>strict 1:1 vanilla parity</strong> — engineered to push performance far beyond an already-optimized mod stack.
</p>

---

## Overview

**I Just Want FPS (`IJWFPS`)** maximizes FPS, smooths frame pacing (`1%` lows), cuts GC stalls, and lowers server tick time without changing visuals, mechanics, redstone, or world generation. Rather than duplicating optimizations covered by `Sodium` or `Lithium`, `IJWFPS` targets the remaining CPU, Vulkan command submission, meshing, allocation, lighting snapshot, worldgen, audio, and entity-tick bottlenecks across the full engine.

## Key Features

- **Zero Setup:** Drop the `.jar` into your `mods/` folder — no configuration files or extra dependencies required (`-Dijwfps.disable.<module|feature>=true` toggles exist for troubleshooting).
- **1:1 Vanilla Parity:** Bit-exact noise/math fast paths (`Perlin`, `SmearedPerlin`, `Xoroshiro128++`), identical entity/particle/fluid behavior, and preserved lighting and rendering across Overworld, Nether, and End.
- **Vulkan & Render Pipeline (`mixin/vulkan/`, `mixin/render/`, `mixin/audio/`):**
  - 3-in-flight `VulkanCommandEncoder` submission pipelining with lazy acquire-wait and inline surface-blit `VK_PIPELINE_STAGE_2_BLIT_BIT_KHR` semaphore sync (`blit/submit` cut from `0.14–0.21 ms` to `0.058–0.066 ms`).
  - Pooled `FrameGraphBuilder` scratch structures, `FramebufferInvalidationBus`, scissor tracking fixes, pooled Vulkan staging buffers, synchronized mapped GPU buffer refcounts, and zero-`CallbackInfo` encoder deduplication.
  - Per-frame Render-thread arena for `PoseStack.Pose`, `Matrix4f`, pooled mutable text glyphs (`IjwfpsMutableGlyph`), cached tooltip wrapping (`SlotWidget`), and `ArmorStandRenderState` reuse.
  - Allocation-free OpenAL `Channel.setSelfPosition` (`alSource3f`) and `Listener` orientation updates, plus per-`ClientLevel` particle light-epoch caching and scratch quaternion rotation.
- **Sodium, Iris & MoreCulling Interop (`mixin/compat/sodium/`, `mixin/compat/iris/`, `mixin/compat/moreculling/`, `mixin/compat/ixeris/`):**
  - **Iris Zero-Shader Bypass:** Removes MixinExtras `@WrapMethod` dispatch overhead across draw calls whenever Iris shaders are inactive, falling back seamlessly when any shader pack is active.
  - **Sodium Meshing & Direct Submission:** Pools `4096`-long `Tree` backing arrays across `SectionTree` / `RenderSectionManager` rebuilds, removes per-entity/glyph `MemoryStack.stackPush()` `ThreadLocal` lookups, unpacks biome slices tightly, and reuses Y-slice color caches.
- **Lighting, Worldgen & Server Tick (`mixin/lighting/`, `mixin/worldgen/`, `mixin/world/`):**
  - **8x8 Structural-Sharing Lighting Snapshots:** Replaces full `Long2ObjectOpenHashMap` and `SkyLightSectionStorage.topSections` map clones on every light swap with 8x8 chunk super-region persistent buckets and `DirectSectionCache`.
  - **Worldgen & Chunk Bit Slicing:** Power-of-two `SimpleBitStorage` cell-index shift specialization, bounded cross-thread `DensityBufferPool` & `MaterialRuleContext` float-array pooling, `Aquifer` state reuse, and `Climate$RTree` fast lookups.
  - **Zero-Iterator Simulation Hotspots:** Array-cached `GoalSelector`, single-player & indexed `Mob.checkDespawn` / `LivingEntity.pushEntities`, no-op neighbor-update skip, and epoch-cached stationary `ItemEntity` collision checks.

## Installation

1. Install **Fabric Loader** for your Minecraft version (check [Releases](https://github.com/hihumanzone/ijwfps/releases) for supported version requirements).
2. Download the latest `ijwfps-*.jar` from [Releases](https://github.com/hihumanzone/ijwfps/releases) and place it in your `.minecraft/mods/` folder.
3. *(Optional)* Pair with the **Recommended Companion Stack** below for maximum FPS.

## Compatibility & Recommended Stack

- **Recommended companion stack:** `Fabric API`, `Sodium`, `Lithium`, `ModernFix`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `MoreCulling`, `Better Block Entities`, `BadOptimizations`, `Cull Leaves`, `Dynamic FPS`, `Reese's Sodium Options`, `Sodium Extra`, `Fast IP Ping`, and `Scoreboard Scale` *(note: `Cull Leaves` thins interior leaf geometry slightly — omit it if you want strict vanilla foliage)*.
- **Additional compatible mods:** `Iris` *(shaders OFF and ON)*, `Ixeris`, `ScalableLux`, `C2ME`, and `VMP`.
  - Redundant or overlapping hooks (such as lighting mixins when `ScalableLux` is installed or tick hooks when `Lithium` is installed) disable themselves automatically in [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java).
- **Declared incompatible (`breaks` in `fabric.mod.json`):** `Moonrise` (`moonrise`) and `Particle Core` (`particle_core`).

---

## Measured Benchmarks

Measured across **3 cold-start trials per configuration** (`1280x720`, VSync OFF, default Render/Simulation Distance `12`, fresh `options.txt`, warm-up discarded and reported separately).

**Best Stack tested:** `Fabric API` + the full **Recommended Companion Stack** listed above.

### Steady-State Client FPS — Average (`1% Low`)

| Configuration | Walking / Terrain | Fly Explore | Fast Travel | Break & Place Blocks | Village & Entities | Redstone & Pistons | Dimension Switch | Menus & Inventory | Warm-up (`tour`) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Vanilla** *(Fabric API baseline)* | `2,240.4` (`336.4`) | `1,677.6` (`289.3`) | `1,560.8` (`177.0`) | `2,322.1` (`350.3`) | `757.1` (`192.4`) | `1,775.9` (`391.6`) | `1,625.7` (`224.9`) | `437.3` (`156.1`) | `505.9` (`85.5`) |
| **Best Stack (`- IJWFPS`)** | `2,242.2` (`330.3`) | `1,947.9` (`358.4`) | `1,805.0` (`241.4`) | `2,321.6` (`363.0`) | `1,230.5` (`300.8`) | `2,130.3` (`488.8`) | `1,963.4` (`322.9`) | `651.2` (`211.0`) | `713.0` (`82.5`) |
| **Best Stack (`+ IJWFPS`)** | **`3,080.5`** (**`404.4`**) | **`2,248.7`** (**`400.2`**) | **`2,251.9`** (**`301.8`**) | **`3,163.9`** (**`427.8`**) | **`1,466.2`** (**`323.7`**) | **`2,717.7`** (**`492.0`**) | **`2,626.3`** (**`393.1`**) | **`810.7`** (**`228.4`**) | **`909.5`** (**`94.0`**) |
| **Gain vs Best Stack** | **`+37.4%`** | **`+15.4%`** | **`+24.8%`** | **`+36.3%`** | **`+19.2%`** (`1.94x` Van) | **`+27.6%`** (`1.53x` Van) | **`+33.8%`** (`1.62x` Van) | **`+24.5%`** (`1.85x` Van) | **`+27.5%`** |

### Key Allocation, Latency & Server Gains (`Best Stack - IJWFPS` -> `Best Stack + IJWFPS`)

- **Multiplayer Client (`mp_client`):** Break & Place `2,208.3 -> 3,043.3 FPS` (**`+37.8%`**), Redstone `2,203.5 -> 2,808.2 FPS` (**`+27.4%`**), Nether `2,610.2 -> 3,322.2 FPS` (**`+27.3%`**), Warm-up `649.3 -> 849.6 FPS` (**`+30.9%`**).
- **Render Allocation Rate:** Warm-up `322.1 -> 155.5 MB/s` (**`-51.7%`**); Menus & Inventory `460.9 -> 307.3 MB/s` (**`-33.3%`**); client JFR GC events across the full tour dropped `263 -> 201` (**`-23.6%`**).
- **Dedicated Server (`mp_server`):** Mean MSPT `6.020 -> 5.808 ms` (`-3.5%`, `-21.3%` vs Vanilla `7.383 ms`), P95 MSPT `12.441 -> 11.703 ms` (`-5.9%`), Peak Heap `1,297 -> 969 MB` (**`-25.3%`**), Server GC count `92.3 -> 78.0` (`-15.5%`).
- **System:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan 1.4), Temurin 25 (`-Xmx4G -XX:+UseG1GC`). Full per-stage, warm-up, multiplayer, and JFR data is archived in [`benchmarks/v3_release/RELEASE_BENCHMARK_REPORT.md`](benchmarks/v3_release/RELEASE_BENCHMARK_REPORT.md).

---

## Changelog

- **v3.0.1:** Fixed randomly dropped sound effects and in-game music caused by OpenAL `Channel` source pooling leaving recycled sources in `AL_STOPPED` (`4116`) instead of `AL_INITIAL` (`4113`), which let `ChannelAccess.scheduleTick()` drop sounds before async buffer/stream loading finished. Removed OpenAL channel pooling while keeping zero-allocation `alSource3f` and `Listener` updates — see [`CHANGELOG.md`](CHANGELOG.md).

## Building from Source

```powershell
.\gradlew.bat test build
```

Built JARs are written to `build/libs/`, and `.\gradlew.bat test` runs `43` JUnit parity and concurrency checks covering lighting structural sharing, frame/entity/matrix pooling, chunk bit slicing, noise/math parity, Vulkan caches, and block update optimizations.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).

---

<p align="center">
  <img src="assets/banner.png" alt="IJWFPS Banner" width="720" />
</p>
