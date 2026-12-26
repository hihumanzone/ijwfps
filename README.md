<p align="center">
  <img src="assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong>,<br />
  built for <strong>strict 1:1 vanilla parity</strong> — engineered to push performance far beyond an already-optimized mod stack.
</p>

> **Note on AI use:** Almost all of the code in this project was written with AI. Humans defined the goals and design, reviewed the code between sessions, and studied the project thoroughly. Every change and addition was benchmarked and tested to confirm that it improves performance without side effects, including parity checks against vanilla. This is not blind AI output — the mod was built with real effort and care, using AI as a tool to make something good.

---

## Overview

**I Just Want FPS (`IJWFPS` `4.0.0`)** maximizes FPS, smooths frame pacing (`1%` and `0.1%` lows), slashes garbage-collection stalls, and accelerates chunk meshing, server AI ticks, lighting, world generation, and resource reloads without changing visuals, sounds, game mechanics, redstone, or world generation. Rather than duplicating optimizations already handled by `Sodium` or `Lithium`, `IJWFPS` targets the remaining CPU, RenderPearl Vulkan command submission and staging, Sodium/Fabric/MoreCulling/Lithium boundary, UI/text, entity/AI, worldgen, and asset-reload bottlenecks across the entire engine.

---

## How It Improves Performance

- **RenderPearl Vulkan Submission & Zero-Copy Direct Staging:** Persistently maps host-visible VMA buffers and lets `ByteBufferBuilder` write vertices directly into a dedicated `HOST_CACHED` Vulkan staging pool (with automatic Write-Combined fallback, pool hysteresis, and runtime circuit breaker), eliminating per-frame CPU-to-staging `memCopy` passes. Also caches `VkFramebuffer` handles with post-`waitIdle` teardown, deduplicates frontend/backend pipeline, descriptor, uniform, and buffer binds, narrows blanket `ALL_COMMANDS` barriers to spec-exact Sync2 masks, records swapchain blits on the primary command buffer, and strips unused GPU diagnostic checkpoints prior to `vkCreateDevice`.
- **Direct Text, GUI, Item & Weather Rendering:** Replaces per-glyph virtual dispatch and matrix churn in `BakedSheetGlyph`, `Font`, `TextFeatureRenderer`, and `GuiRenderer` with direct native vertex writes, pooled frame-scoped `PoseStack.Pose`/`Matrix4f` slabs, reusable glyph visitors, single-pass `ItemFeatureRenderer` batching, and column-cached `WeatherEffectRenderer` lookups (`+131%` dense text/F3 FPS, `+48%` GUI/tooltip FPS, `-67%` render allocations).
- **Entity, Particle & Sodium/FRAPI Batching:** Accelerates entity and item rendering with O(1) lazy `EntityRenderer` lookup under `ModernFix`/`BadOptimizations`, primitive shared-flag mirrors, zero-axis-specialized `VarHandle` ZYX matrix rotations (`2×` faster), pure-vanilla `BlockStateModel` fast paths bypassing per-frame `MutableMeshImpl` allocations (`-100%`), three-axis cardinal normal reuse with a 16-slot direct-mapped serializer cache, and epoch-invalidated particle lighting with batched quad emission (`+60%` entity FPS, `+53%` active particle FPS).
- **Terrain Meshing & Culling Seam (`Sodium` + `MoreCulling` + `Lithium`):** Eliminates per-block capturing lambda allocations (`BlockRenderer`), caches block-state render-shape and tag dispatch flags without bloating `BlockState`, unpacks paletted sub-boxes via contiguous bit-width word loops, fixes `DirectionalVisGraph` early-exit pruning with zero heap allocations (`3.97×` faster), and reuses Y-column biome/color slices during Sodium chunk compilation (`-29.3%` per-section meshing latency on top of `Sodium`).
- **Server Entity AI, Pathfinder, Lighting & Direct Chunk NBT:** Replaces full `TimSort` scans in `NearestItemSensor` with single-pass minimum tracking and Schwartzian distance sorting in `NearestLivingEntitySensor`, packs `WalkNodeEvaluator` path-type sets into 32-bit bitmasks, bypasses redundant block-effect checks on idle entities, adds zero-alloc spatial chunk caching and direct border/interior light propagation, compacts small Lithium `CompoundTag` maps (`32 B/instance`), and serializes chunk palette/biome NBT directly without DFU `DataResult` churn (`-18.4%` server entity MSPT, `-4.7%` light updates, `-13.3%` paletted reads).
- **World Generation & Asset Reload Fast Paths:** Caches 12-cell `NoiseBasedAquifer` columns, pools worker-thread `DensityBuffer` scratch arrays, converts `Climate.RTree` queries to contiguous `long[]` Structure-of-Arrays with bitmask fiddle math, flattens and fuses `SurfaceRules` evaluators, hoists `PerlinNoise`/`SmearedPerlinNoise` tables and inline `Xoroshiro128++` math, keeps `ModernFix` `LazyGlyphProvider` truly lazy across reload `prepare`/`apply` (deferring `§k` width tables until first use), and accelerates texture mipmap coverage, `solidify`, and `NativeImage.copyRect` — all verified bit-exact against vanilla.

---

## Compatibility & Recommended Stack

- **Recommended Companion Stack:**
  - `Fabric API`, `Sodium`, `Lithium`, `ModernFix`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `MoreCulling`, `Better Block Entities`, `BadOptimizations`, `Cull Leaves`, `Dynamic FPS`, `Reese's Sodium Options`, `Sodium Extra`, and `Fast IP Ping`.
  - *Note:* `Cull Leaves` thins interior leaf geometry slightly—omit it if you want strict vanilla foliage.
- **Additional Compatible Mods & External Overrides:**
  - `Iris` *(both shaders OFF and ON)*, `ScalableLux`, `C2ME`, and `VMP`.
  - Overlapping hooks and version-bound companion interop features disable themselves automatically in [`IjwfpsMixinPlugin`](src/main/java/com/ijwfps/registry/IjwfpsMixinPlugin.java) if a companion mod is absent or updates across a breaking range.
  - **For mod authors (zero-config for players):** Any mod can disable individual `IJWFPS` features or domain wildcards via `custom."ijwfps:overrides"` in its `fabric.mod.json` (for example, `{"vulkan.checkpoints": false, "worldgen.*": false}`), with automatic transitive dependency cascading.
- **Declared Incompatible (`breaks` in `fabric.mod.json`):**
  - `Moonrise` (`moonrise`) and `Particle Core` (`particle_core`).

---

## Performance Comparison

Live, synchronized side-by-side gameplay capture comparing the **complete 16-mod companion stack without `IJWFPS`** (left) against the **exact same configuration with `IJWFPS` added** (right). *(Captured on `IJWFPS 3.0.1`; `4.0.0` substantially expands these gains across draw calls, entities, particles, text/HUD, GUI, meshing, server AI, lighting, worldgen, and asset reloads — see Measured Benchmarks below.)*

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

### Measured Differences (`10.0 s` Flight Window — Capture Run)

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

## Measured Benchmarks (`IJWFPS 4.0.0`)

Measured across **5 interleaved cold-start trials** for `Best Stack (- IJWFPS)` vs `Best Stack (+ IJWFPS 4.0.0)` (analyzed with Kalibera-Jones hierarchical bootstrap, `B = 10,000`) and **3 cold-start trials** for `Vanilla` (`1280×720`, VSync OFF, uncapped FPS, default Render/Simulation Distance `12`, fresh `options.txt`, fixed spectator camera with `0.00000` coordinate drift, warm-up discarded and reported separately via `Warm Min`, AC power).

**Best Stack tested:** `Fabric API` + the full **Recommended Companion Stack** (`16` mods).

### Steady-State Client FPS — Average (`1% Low` · `Warm-Up Min`)

| Configuration | Dense Base Draw | Dense Entities | Dense Particles | Dense Text & F3 HUD | Dense GUI & Tooltips | Biome-Blend Meshing (`r=5`) |
|---|---:|---:|---:|---:|---:|---:|
| **Vanilla** *(Fabric API baseline)* | `476.8` (`137.8` · `23.7`) | `213.6` (`89.0` · `24.3`) | `1,057.0` (`192.6` · `35.0`) | `167.5` (`72.8` · `22.3`) | `417.8` (`125.3` · `31.0`) | `1,197.5` (`126.2` · `34.4`) |
| **Best Stack (`- IJWFPS`)** | `746.8` (`168.1` · `28.3`) | `321.6` (`111.5` · `18.0`) | `1,235.8` (`215.5` · `23.5`) | `182.5` (`72.3` · `15.0`) | `638.9` (`151.6` · `21.7`) | `1,714.1` (`245.7` · `24.9`) |
| **Best Stack (`+ IJWFPS 4.0.0`)** | **`1,091.3`** (`278.1` · `27.8`) | **`515.8`** (`165.6` · `21.6`) | **`1,888.9`** (`320.9` · `23.7`) | **`422.3`** (`134.4` · `15.6`) | **`944.5`** (`248.6` · `25.9`) | **`1,913.2`** (`311.3` · `24.3`) |
| **Gain vs Best Stack** *(vs Vanilla)* | **`+46.1%`** *(`+128.9%`)* | **`+60.4%`** *(`+141.5%`)* | **`+52.8%`** *(`+78.7%`)* | **`+131.3%`** *(`+152.1%`)* | **`+47.8%`** *(`+126.1%`)* | **`+11.6%`** *(`+59.8%`)* |

- **Additional Client Workloads (`Best Stack - IJWFPS` → `Best Stack + IJWFPS 4.0.0`, `n = 3`):**
  - **Animated Sprites & Audio (`W13`):** `1,383.1 → 1,906.9 FPS` (**`+37.9%`**, `1%` low `229.3 → 310.8`, `+35.6%`).
  - **Fast Flight / Chunk Streaming (`W7`):** `1,794.3 → 1,881.0 FPS` (**`+4.8%`**, `1%` low `337.1 → 361.7`, `+7.3%`).

### Meshing, Server, Worldgen, Reload & Allocation Highlights (`Best Stack - IJWFPS` → `Best Stack + IJWFPS 4.0.0`)

- **Chunk Meshing Throughput (`~16.2k` sections/trial, JFR `MethodTiming`):** `ChunkBuilderMeshingTask.execute` dropped `1,577.7 → 1,115.3 µs/section` (**`-29.3%` meshing time / `+41.5%` throughput** on top of `Sodium`), cutting GC pauses `98.6 → 65.0 ms` (**`-34.1%`**).
- **Server Entity AI & Physics (`W8`, `n = 5`):** `16.91 → 13.80 mspt` (**`-18.4%`** vs Best Stack, **`-50.3%`** vs Vanilla `27.78 mspt`), with p95 tick time cut `21.32 → 16.68 ms` (**`-21.8%`**), server allocations `-21.9%`, and GC pauses `-24.1%`.
- **World Generation (`256` Overworld + `64` Nether chunks, `n = 5`):** `15.83 → 13.85 ms/chunk` (**`-12.5%`** vs Best Stack, **`-13.8%`** vs Vanilla `16.07 ms/chunk`), with **100% bit-exact 3-dimension worldgen `SHA-256` parity** against Vanilla.
- **Lighting Cascade (`RD=12`, `n = 5`):** `705.4 → 672.0 ms` light updates (**`-4.7%`** vs Best Stack, **`-7.6%`** vs Vanilla `727.5 ms`), `11.41 → 11.17 mspt`, and GC pauses cut `6.8 → 4.2 ms` (**`-38.2%`**).
- **Paletted Block Reads (`4M` `PalettedContainer.get()`, `n = 5`):** `171.5 → 148.7 ms` (**`-13.3%`** vs Best Stack, **`-23.0%`** vs Vanilla `193.1 ms`).
- **Resource Reload (`F3 + T`, `n = 5`):** First reload `700.4 → 655.6 ms` (`-6.4%`), reload allocations cut `207.6 → 164.6 MiB` (**`-20.7%`**), and reload worker CPU cut **`-23.3%`**.
- **Render Allocations & GC Stalls (`W1` / `W3` / `W4_text_f3`):** Render allocations dropped `-24.7%` (`443.6 → 334.0 MiB/s`, GC `-44.1%`) on dense base draw, `-67.9%` (`432.5 → 138.8 MiB/s`, GC `-42.5%`) on active particles, and `-66.7%` (`1,641.6 → 547.1 MiB/s`, GC `-47.7%`) on dense text & F3 HUD.
- **Parity Verification:** Passed all 5 automated differential parity layers — exact 3-way Overworld/Nether/End `SHA-256`, Golden-Frame pixel diff & NVIDIA FLIP 1.7 (`0` differing pixels on text/HUD), LunarG Vulkan Synchronization Validation (`0` errors, `0` sync hazards), Audio Differential Oracle (`0` dropped sounds), and `2×` live reload + external override probes.
- **Test System:** Intel Core Ultra 7 255HX, NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan 1.4), Java 25 (`-Xms512M -Xmx4096M -XX:+UseG1GC`).

---

## Building from Source

```powershell
.\gradlew.bat check build
```

Built JARs are written to `build/libs/`. Running `.\gradlew.bat check` executes `71` JUnit 5 and `jqwik` property-based parity, layout, and bytecode-hygiene tests alongside SpotBugs, Spotless, and Fabric access-widener validation.

## License

Licensed under the **MIT License** — see [`LICENSE`](LICENSE).

---

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>
