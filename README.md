<p align="center">
  <img src="assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong>,<br />
  built for <strong>strict 1:1 vanilla parity</strong> — engineered to push performance far beyond an already-optimized mod stack.
</p>

---

## Overview

**I Just Want FPS (`IJWFPS`)** maximizes FPS, smooths frame pacing (`1%` lows), cuts garbage-collection stalls, and lowers server tick time without changing visuals, game mechanics, redstone, or world generation. Rather than duplicating optimizations already handled by `Sodium` or `Lithium`, `IJWFPS` targets the remaining CPU, Vulkan command submission, meshing, allocation, lighting snapshot, worldgen, audio, and entity-tick bottlenecks across the engine.

---

## How It Improves Performance

- **Vulkan Submission Pipelining & GPU Sync:** Pipelines up to 3 in-flight `VulkanCommandEncoder` frames with lazy acquire-waits, inline surface-blit semaphore barriers (`VK_PIPELINE_STAGE_2_BLIT_BIT_KHR`), and pooled staging and frame-graph buffers. This prevents the CPU and GPU from stalling on each other, cutting `blit/submit` time from `0.14–0.21 ms` down to `0.058–0.066 ms`.
- **Render-Thread Allocation Arenas & Object Pooling:** Replaces short-lived per-frame objects—such as `PoseStack.Pose`, `Matrix4f`, text glyphs (`IjwfpsMutableGlyph`), cached tooltip wrapping, and `ArmorStandRenderState`—with reusable frame-scoped arenas and pools. Fewer transient allocations mean less garbage-collection pressure, cutting render allocation rates by up to `51.7%` and lifting `1%` low FPS.
- **Sodium, Iris & MoreCulling Interop:** Pools `4096`-entry `Tree` backing arrays across Sodium section rebuilds, bypasses Iris `@WrapMethod` shader dispatch overhead whenever no shader pack is active, and eliminates per-entity/glyph `MemoryStack.stackPush()` `ThreadLocal` lookups. This removes redundant CPU overhead during chunk meshing and rendering while preserving exact visual output.
- **8x8 Structural-Sharing Lighting Snapshots:** Replaces full `Long2ObjectOpenHashMap` and `SkyLightSectionStorage` map clones on every lighting update with persistent `8x8` chunk super-region buckets and a `DirectSectionCache`. Sharing unchanged buckets keeps lighting updates lightweight and prevents memory spikes while flying or loading chunks.
- **Bit-Exact Worldgen, Noise & Audio Fast Paths:** Specializes power-of-two `SimpleBitStorage` bit slicing, pools `DensityBuffer` and `MaterialRuleContext` worldgen arrays, uses bit-exact `Perlin`, `SmearedPerlin`, and `Xoroshiro128++` math paths, caches per-level particle lighting, and updates OpenAL `Channel` and `Listener` state without `float[]` allocations. These reduce per-sample overhead across chunk generation, particles, and sound without altering outputs.
- **Zero-Iterator Tick & Entity Simulation:** Replaces iterator-heavy `GoalSelector`, `Mob.checkDespawn`, `LivingEntity.pushEntities`, and stationary `ItemEntity` collision paths with array-cached and epoch-cached lookups, and skips no-op block neighbor updates. This reduces main-thread CPU work and tick time (`MSPT`) in dense bases and villager-heavy areas.

---

## Compatibility & Recommended Stack

- **Recommended Companion Stack:**
  - `Fabric API`, `Sodium`, `Lithium`, `ModernFix`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `MoreCulling`, `Better Block Entities`, `BadOptimizations`, `Cull Leaves`, `Dynamic FPS`, `Reese's Sodium Options`, `Sodium Extra`, and `Fast IP Ping`.
  - *Note:* `Cull Leaves` thins interior leaf geometry slightly—omit it if you want strict vanilla foliage.
- **Additional Compatible Mods:**
  - `Iris` *(both shaders OFF and ON)*, `Ixeris`, `ScalableLux`, `C2ME`, and `VMP`.
  - Overlapping hooks (such as lighting mixins when `ScalableLux` is present or tick hooks when `Lithium` is present) disable themselves automatically in [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java).
- **Declared Incompatible (`breaks` in `fabric.mod.json`):**
  - `Moonrise` (`moonrise`) and `Particle Core` (`particle_core`).

---

## Measured Benchmarks

Measured across **3 cold-start trials per configuration** (`1280x720`, VSync OFF, default Render/Simulation Distance `12`, fresh `options.txt`, with warm-up discarded and reported separately).

**Best Stack tested:** `Fabric API` + the full **Recommended Companion Stack**.

### Steady-State Client FPS — Average (`1% Low`)

| Configuration | Walking / Terrain | Fly Explore | Fast Travel | Break & Place Blocks | Village & Entities | Redstone & Pistons | Dimension Switch | Menus & Inventory | Warm-up (`tour`) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Vanilla** *(Fabric API baseline)* | `2,240.4` (`336.4`) | `1,677.6` (`289.3`) | `1,560.8` (`177.0`) | `2,322.1` (`350.3`) | `757.1` (`192.4`) | `1,775.9` (`391.6`) | `1,625.7` (`224.9`) | `437.3` (`156.1`) | `505.9` (`85.5`) |
| **Best Stack (`- IJWFPS`)** | `2,242.2` (`330.3`) | `1,947.9` (`358.4`) | `1,805.0` (`241.4`) | `2,321.6` (`363.0`) | `1,230.5` (`300.8`) | `2,130.3` (`488.8`) | `1,963.4` (`322.9`) | `651.2` (`211.0`) | `713.0` (`82.5`) |
| **Best Stack (`+ IJWFPS`)** | **`3,080.5`** (**`404.4`**) | **`2,248.7`** (**`400.2`**) | **`2,251.9`** (**`301.8`**) | **`3,163.9`** (**`427.8`**) | **`1,466.2`** (**`323.7`**) | **`2,717.7`** (**`492.0`**) | **`2,626.3`** (**`393.1`**) | **`810.7`** (**`228.4`**) | **`909.5`** (**`94.0`**) |
| **Gain vs Best Stack** | **`+37.4%`** | **`+15.4%`** | **`+24.8%`** | **`+36.3%`** | **`+19.2%`** (`1.94x` Van) | **`+27.6%`** (`1.53x` Van) | **`+33.8%`** (`1.62x` Van) | **`+24.5%`** (`1.85x` Van) | **`+27.5%`** |

### Allocation, Latency & Server Highlights (`Best Stack - IJWFPS` → `Best Stack + IJWFPS`)

- **Multiplayer Client (`mp_client`):** Break & Place `2,208.3 → 3,043.3 FPS` (**`+37.8%`**), Redstone `2,203.5 → 2,808.2 FPS` (**`+27.4%`**), Nether `2,610.2 → 3,322.2 FPS` (**`+27.3%`**), Warm-up `649.3 → 849.6 FPS` (**`+30.9%`**).
- **Render Allocation Rate:** Warm-up `322.1 → 155.5 MB/s` (**`-51.7%`**); Menus & Inventory `460.9 → 307.3 MB/s` (**`-33.3%`**); client JFR GC events across the full tour dropped `263 → 201` (**`-23.6%`**).
- **Dedicated Server (`mp_server`):** Mean MSPT `6.020 → 5.808 ms` (`-3.5%`, `-21.3%` vs Vanilla `7.383 ms`), P95 MSPT `12.441 → 11.703 ms` (`-5.9%`), Peak Heap `1,297 → 969 MB` (**`-25.3%`**), Server GC count `92.3 → 78.0` (`-15.5%`).
- **Test System:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan 1.4), Temurin 25 (`-Xmx4G -XX:+UseG1GC`). Full per-stage, warm-up, multiplayer, and JFR data is archived in [`benchmarks/v3_release/RELEASE_BENCHMARK_REPORT.md`](benchmarks/v3_release/RELEASE_BENCHMARK_REPORT.md).

---

## Building from Source

```powershell
.\gradlew.bat test build
```

Built JARs are written to `build/libs/`. Running `.\gradlew.bat test` executes `43` JUnit parity and concurrency checks covering lighting structural sharing, frame/entity/matrix pooling, chunk bit slicing, noise/math parity, Vulkan caches, and block update optimizations.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).

---

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>
