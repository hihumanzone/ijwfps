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

## Performance Comparison

Live, synchronized side-by-side gameplay capture comparing the **complete 16-mod companion stack without `IJWFPS`** (left) against the **exact same configuration with `IJWFPS` added** (right).

### Testing Conditions

- **Identical environment & settings:** Separate clean test instance with fresh default configs, `1280×720` windowed resolution, VSync **OFF**, uncapped FPS (`maxFps: 260`), default Render & Simulation Distance **`12`**, `guiScale: 3`, and chat hidden.
- **Identical world & camera path:** Both runs load a fresh copy of the same pre-built world snapshot at fixed starting coordinates `(0.5, 226.5, -35.0)` facing south (`yaw 0.0°`, `pitch 14.0°`), warm up idle for **`18 s`** + **`3.5 s`** with the native `F3 + 2` debug overlay active, then fly continuously forward (`W` held for `10.0 s`) over three dense stress zones: **Village Plaza** (`72` mobs + `36` lecterns) → **Dense Courtyard** (`64` chests, `48` signs, `48` banners, `16` smoking campfires, `100` armored armor stands) → **Redstone & Pistons** (`4` pulsing piston/slime/lamp arrays).
- **Measurement tools:** Unmodified gameplay video (`60 FPS` QuickSync hardware capture on Intel iGPU, synchronized to sky motion onset), per-frame timings recorded via a zero-allocation render-loop `-javaagent` timing tap alongside native in-game `F3 + 2` counters, Java Flight Recorder (`settings=default`), `-Xlog:gc`, and `nvidia-smi` (`5 Hz`). Captured sequentially on an idle machine (Intel Core Ultra 7 255HX, RTX 5070 Laptop GPU, Java 25, `512 MiB–4096 MiB` G1GC).

### Side-by-Side Gameplay & Live Telemetry

<p align="center">
  <img src="assets/performance_comparison.gif" alt="Side-by-side Minecraft gameplay comparison: Without Mod (16 Companion Mods) vs With Mod (+ IJWFPS)" width="100%" />
</p>

### Configurations Compared

Every setting, resource pack state, world save, and companion mod is identical apart from **`IJWFPS`**:

| Without Mod (`16` Mods) | With Mod (`17` Mods) |
|---|---|
| `BadOptimizations 3.0.2` | `BadOptimizations 3.0.2` |
| `Better Block Entities 1.4.1` | `Better Block Entities 1.4.1` |
| `Cloth Config 26.4.173` | `Cloth Config 26.4.173` |
| `Cull Leaves 4.1.2` | `Cull Leaves 4.1.2` |
| `Dynamic FPS 3.11.11` | `Dynamic FPS 3.11.11` |
| `Entity Culling 1.12.3` | `Entity Culling 1.12.3` |
| `Fabric API 0.169.4` | `Fabric API 0.169.4` |
| `Fast IP Ping 1.0.13` | `Fast IP Ping 1.0.13` |
| `FerriteCore 9.0.0` | `FerriteCore 9.0.0` |
| `ImmediatelyFast 1.18.0` | `ImmediatelyFast 1.18.0` |
| — | **`IJWFPS 3.0.1`** *(added)* |
| `Lithium 0.27.0` | `Lithium 0.27.0` |
| `ModernFix 5.27.21-build.3` | `ModernFix 5.27.21-build.3` |
| `MoreCulling 1.10.0-beta.1` | `MoreCulling 1.10.0-beta.1` |
| `Reese's Sodium Options 2.2.9` | `Reese's Sodium Options 2.2.9` |
| `Sodium Extra 0.9.9` | `Sodium Extra 0.9.9` |
| `Sodium 0.9.4` | `Sodium 0.9.4` |

<details>
<summary>Exact JAR files active in the two recorded instances (<code>16</code> vs <code>17</code>)</summary>

| Without Mod (`.jar`) | With Mod (`.jar`) |
|---|---|
| `BadOptimizations-3.0.2-26.1-4.jar` | `BadOptimizations-3.0.2-26.1-4.jar` |
| `bbe-fabric-1.4.1+mc26.4.jar` | `bbe-fabric-1.4.1+mc26.4.jar` |
| `cloth-config-fabric-26.4.173.jar` | `cloth-config-fabric-26.4.173.jar` |
| `cullleaves-fabric-4.1.2+26.4.jar` | `cullleaves-fabric-4.1.2+26.4.jar` |
| `dynamic-fps-3.11.11+minecraft-26.4.0-fabric.jar` | `dynamic-fps-3.11.11+minecraft-26.4.0-fabric.jar` |
| `entityculling-fabric-1.12.3-mc26.4.jar` | `entityculling-fabric-1.12.3-mc26.4.jar` |
| `fabric-api-0.169.4+26.4.1.jar` | `fabric-api-0.169.4+26.4.1.jar` |
| `fast-ip-ping-v1.0.13-mc26.4.jar` | `fast-ip-ping-v1.0.13-mc26.4.jar` |
| `ferritecore-9.0.0-fabric.jar` | `ferritecore-9.0.0-fabric.jar` |
| `ImmediatelyFast-Fabric-1.18.0+26.4.jar` | `ImmediatelyFast-Fabric-1.18.0+26.4.jar` |
| — | **`ijwfps-3.0.1+mc26.4.jar`** |
| `lithium-fabric-0.27.0+mc26.4.jar` | `lithium-fabric-0.27.0+mc26.4.jar` |
| `modernfix-5.27.21-build.3.jar` | `modernfix-5.27.21-build.3.jar` |
| `moreculling-fabric-26.4-1.10.0-beta.1.jar` | `moreculling-fabric-26.4-1.10.0-beta.1.jar` |
| `reeses-sodium-options-fabric-2.2.9+mc26.4.jar` | `reeses-sodium-options-fabric-2.2.9+mc26.4.jar` |
| `sodium-extra-fabric-0.9.9+mc26.4.jar` | `sodium-extra-fabric-0.9.9+mc26.4.jar` |
| `sodium-fabric-0.9.4+mc26.4.jar` | `sodium-fabric-0.9.4+mc26.4.jar` |

</details>

### Measured Differences (`10.0 s` Flight Window)

| Metric | Without Mod (`16` Mods) | With Mod (`+ IJWFPS`) | Difference |
|---|---:|---:|---:|
| **Rendered Frames** | `5,797` | **`6,833`** | **`+1,036` frames (`+17.9%`)** |
| **Average FPS** *(FrameTap / JFR `ClientFps`)* | `578.8` *(JFR `555.3`)* | **`682.7`** *(JFR **`650.8`**)* | **`+18.0%`** *(JFR `+17.2%`)* |
| **Median (`P50`) FPS** | `751.8` | **`852.0`** | **`+13.3%`** |
| **1% Low FPS** *(worst 1% frames)* | `124.8` | **`151.7`** | **`+21.6%`** |
| **0.1% Low FPS** *(worst 0.1% frames)* | `76.0` | **`77.4`** | **`+1.8%`** |
| **Mean Frame Time** | `1.728 ms` | **`1.465 ms`** | **`-15.2%`** |
| **P95 / P99 Frame Time** | `3.529 ms` / `5.609 ms` | **`2.932 ms`** / **`4.537 ms`** | **`-16.9%`** / **`-19.1%`** |
| **Frame-Time Jitter (Stdev)** | `1.095 ms` | **`0.897 ms`** | **`-18.1%`** |
| **Slow Frames (`> 4 ms`)** | `3.29%` | **`1.38%`** | **`-58.1%` fewer spikes** |
| **Total Allocation Rate** *(all threads, JFR)* | `734.4 MiB/s` (`8,212.6 MiB`) | **`585.3 MiB/s`** (`6,528.7 MiB`) | **`-20.3%`** (`-149.1 MiB/s`) |
| **Young GC Cycles / Total STW Pause** *(JFR)* | `26` young / `186.96 ms` | **`22`** young / **`169.54 ms`** | **`-15.4%`** GCs / **`-9.3%`** pause |
| **Integrated Server MSPT** *(JFR)* | `6.57 ms` *(max `10.62 ms`)* | **`6.03 ms`** *(max `10.12 ms`)* | **`-8.2%`** |
| **JVM CPU Utilization** *(JFR)* | `22.01%` | **`20.51%`** | **`-6.8%` less CPU** |
| **GPU Utilization** *(`nvidia-smi`)* | `32.1%` *(avg `706 MiB` VRAM)* | **`34.0%`** *(avg `708 MiB` VRAM)* | **`+1.9 pp` better fed** |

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
