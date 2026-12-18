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

**I Just Want FPS (`IJWFPS` `3.5.0`)** maximizes FPS, smooths frame pacing (`1%` lows), cuts garbage-collection stalls, and accelerates chunk meshing, world generation, and palette reads without changing visuals, sounds, game mechanics, redstone, or world generation. Rather than duplicating optimizations already handled by `Sodium` or `Lithium`, `IJWFPS` targets the remaining CPU, RenderPearl Vulkan command submission, Sodium/MoreCulling/Lithium boundary, particle lighting, worldgen noise, and tick allocation bottlenecks across the engine.

---

## How It Improves Performance

- **RenderPearl Vulkan Command & Barrier Efficiency:** Caches `VkFramebuffer` handles per encoder with post-`waitIdle` teardown, deduplicates frontend/backend pipeline, descriptor, uniform, and vertex-buffer binds, narrows blanket `ALL_COMMANDS` barriers to spec-exact Sync2 stage/access masks, records surface blits directly onto the primary command buffer, keeps host-visible VMA buffers persistently mapped, and strips unused diagnostic GPU checkpoints prior to `vkCreateDevice`.
- **Direct Vertex & Frame-Scoped Render Fast Paths:** Coalesces `StagedVertexBuffer` vertex and index uploads behind a single scoped barrier, replaces `RenderTypeFeatureRenderer`'s $O(N^2)$ group scan with a zero-allocation single-item path, caches `GuiRenderer` pipelines and buffer slices, and pools frame-scoped `PoseStack.Pose` and `Matrix4f` slabs inside `SubmitNodeCollection` (`-73%` submission allocations).
- **Sodium, MoreCulling & Lithium Interop:** Eliminates per-block capturing lambda allocations (`-99.4%` `BlockRenderer` allocations), bypasses per-face `CallbackInfoReturnable` boxing in `MoreCulling`, reuses Y-column biome/color slices during Sodium chunk meshing (`7×` faster `LevelBiomeSlice`), introduces a singleton uniform section container and zero-allocation `LevelSlice` unpacking, batches entity/model/glyph/particle writes directly to raw `BufferBuilder` memory via a 16-slot direct-mapped serializer cache, and compacts small Lithium `CompoundTag` maps (`32 B/instance`).
- **Epoch-Invalidated Particle Lighting & Zero-Alloc Quads:** Caches per-particle lightmap coordinates keyed to a world light-update epoch (`+18%` particle FPS even under active redstone updates) and reuses a scratch `Quaternionf` during `SingleQuadParticle` emission (`-99.9%` per-quad quaternion allocations, `-20%` to `-47%` GC pauses).
- **Bit-Exact Worldgen, Noise, Palette & Entity Tick Fast Paths:** Hoists permutation/fade tables and contiguous Y-run loops in `PerlinNoise` and `SmearedPerlinNoise`, uses zero-allocation inline `Xoroshiro128++` math in `VerticalGradientCondition`, reuses `OreFeature` and `Climate.RTree` scratch buffers, eliminates per-column `HashSet` allocations in `CachedChunkBiomeResolver`, accelerates 4-bit `PalettedContainer.get()` lookups (`-22.3%` palette read time), and skips empty `EntityFluidInteraction` iterator allocations on dry entities (`-63%` fluid-check allocations) — all verified bit-exact against vanilla.

---

## Compatibility & Recommended Stack

- **Recommended Companion Stack:**
  - `Fabric API`, `Sodium`, `Lithium`, `ModernFix`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `MoreCulling`, `Better Block Entities`, `BadOptimizations`, `Cull Leaves`, `Dynamic FPS`, `Reese's Sodium Options`, `Sodium Extra`, and `Fast IP Ping`.
  - *Note:* `Cull Leaves` thins interior leaf geometry slightly—omit it if you want strict vanilla foliage.
- **Additional Compatible Mods:**
  - `Iris` *(both shaders OFF and ON)*, `ScalableLux`, `C2ME`, and `VMP`.
  - Overlapping hooks (such as non-Sodium render fallbacks when `Sodium` is present or validation strips when `Lithium` is present) disable themselves automatically in [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/mixin/IjwfpsMixinPlugin.java).
- **Declared Incompatible (`breaks` in `fabric.mod.json`):**
  - `Moonrise` (`moonrise`) and `Particle Core` (`particle_core`).

---

## Performance Comparison

Live, synchronized side-by-side gameplay capture comparing the **complete 16-mod companion stack without `IJWFPS`** (left) against the **exact same configuration with `IJWFPS` added** (right). *(Captured on `IJWFPS 3.0.1`; `3.5.0` refines the same core pipeline with `54%` fewer mixins, restored parity, and equal or higher draw, particle, worldgen, lighting, and palette performance — see Measured Benchmarks below.)*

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

## Measured Benchmarks (`IJWFPS 3.5.0`)

Measured across **3 cold-start trials per configuration** (`1280×720`, VSync OFF, uncapped FPS, default Render/Simulation Distance `12`, fresh `options.txt`, with `10 s` warm-up discarded and reported separately via `Warm Min`, followed by `12 s` steady-state measurement + JFR).

**Best Stack tested:** `Fabric API` + the full **Recommended Companion Stack** (`16` mods).

### Steady-State Client FPS — Average (`1% Low` · `Warm-Up Min`)

| Configuration | Dense Base Draw | Dense Entities | Dense Particles | Dense Text & HUD | Biome-Blend Meshing (`r=5`) |
|---|---:|---:|---:|---:|---:|
| **Vanilla** *(Fabric API baseline)* | `437.4` (`93.4` · `29.4`) | `209.1` (`57.7` · `22.0`) | `918.4` (`146.7` · `35.5`) | `739.2` (`126.7` · `34.2`) | `1,110.6` (`78.5` · `37.9`) |
| **Best Stack (`- IJWFPS`)** | `647.0` (`122.7` · `23.8`) | `294.5` (`71.2` · `21.8`) | `1,128.7` (`162.8` · `23.4`) | `805.9` (`133.4` · `13.6`) | `1,938.9` (`361.0` · `27.4`) |
| **Best Stack (`+ IJWFPS 3.5.0`)** | **`847.7`** (`130.4` · `28.8`) | **`350.8`** (`81.2` · `20.9`) | **`1,455.5`** (`188.7` · `23.1`) | **`867.4`** (`137.7` · `7.7`) | **`2,062.4`** (`386.9` · `24.7`) |
| **Gain vs Best Stack** *(vs Vanilla)* | **`+31.0%`** *(`+93.8%`)* | **`+19.1%`** *(`+67.8%`)* | **`+29.0%`** *(`+58.5%`)* | **`+7.6%`** *(`+17.3%`)* | **`+6.4%`** *(`+85.7%`)* |

### Server, Worldgen & Allocation Highlights (`Best Stack - IJWFPS` → `Best Stack + IJWFPS 3.5.0`)

- **World Generation (`256` Overworld + `64` Nether chunks):** `15.781 → 14.797 ms/chunk` (**`-6.2%`** vs Best Stack, **`-8.9%`** vs Vanilla `16.240 ms/chunk`), with GC STW pause time reduced `51.7 → 43.5 ms` (**`-15.9%`**) and **100% bit-exact identical world SHA-256** against Vanilla.
- **Paletted Block Reads (`4M` `PalettedContainer.get()`):** `184.6 → 143.4 ms` (**`-22.3%`** vs Best Stack, **`-26.3%`** vs Vanilla `194.7 ms`).
- **Lighting (`RD=12` sky + block propagation):** `715.8 → 700.6 ms` light updates, `12.119 → 12.074 mspt` (`-6.2%` vs Vanilla `12.874 mspt`), with GC STW cut `14.0 → 5.5 ms`.
- **Render Allocation & GC (`F_particles` / `F_draw`):** Render allocations dropped `327.8 → 126.3 KiB/frame` (`-61.5%`) and GC STW dropped `105.8 → 56.0 ms` (`-47.1%`) on `F_particles`; `640.4 → 433.1 KiB/frame` (`-32.4%`) on `F_draw`.
- **Test System:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan 1.4), Java 25 (`-Xms512M -Xmx4096M -XX:+UseG1GC`).

---

## Building from Source

```powershell
.\gradlew.bat test build
```

Built JARs are written to `build/libs/`. Running `.\gradlew.bat test` executes `25` JUnit parity and lifecycle checks across `13` test classes covering Vulkan framebuffer/descriptor caches, `IjwfpsSmallTagMap`, render frame arenas, noise/math parity, and worldgen structures.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).

---

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>
