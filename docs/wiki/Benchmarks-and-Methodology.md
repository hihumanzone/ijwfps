# Benchmarks & Methodology

Every performance claim for **IJWFPS `4.0.0`** comes from real, automated, interleaved benchmarks run in an isolated test instance with fresh default settings on AC power. Nothing is extrapolated or estimated.

---

## Test Environment & Methodology

- **Hardware:** Intel Core Ultra 7 255HX · NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan `1.4.357` / driver `621.47`)
- **Runtime:** Java `25.0.1` (`-Xms512M -Xmx4096M -XX:+UseG1GC`) · Minecraft `26.4.1` · Fabric Loader `0.20.1` · Fabric API `0.170.1+26.4.1`
- **Game Settings:** Fresh `options.txt` per trial, `1280×720` windowed, VSync **OFF**, uncapped FPS (`maxFps: 260`), default Render Distance `12` and Simulation Distance `12`, AC power verified (`BatteryStatus=2`), idle machine, sequential single-process runs.
- **Camera & Warm-Up Discipline:** Fixed camera with `0.00000` coordinate/rotation drift (`100.0%` active focus verified to prevent `Dynamic FPS` background throttling); warm-up window discarded and reported separately via `Warm-Up Min`.
- **Statistical Analysis:** **5 interleaved cold-start trials** for `Best Stack (- IJWFPS)` vs. `Best Stack (+ IJWFPS 4.0.0)` analyzed with **Kalibera-Jones hierarchical bootstrap** (`B = 10,000` resamples, `95%` confidence intervals), plus **3 cold-start trials** for the `Vanilla` (`Fabric API`) baseline.
- **Best Stack Tested (`16` Companion Mods):** `Fabric API 0.170.1`, `Sodium 0.9.4`, `Lithium 0.27.1`, `ModernFix 5.27.21-build.3`, `FerriteCore 9.0.0`, `ImmediatelyFast 1.18.1`, `Entity Culling 1.12.3`, `MoreCulling 1.10.0-beta.1`, `Better Block Entities 1.5.1`, `BadOptimizations 3.0.2`, `Cull Leaves 4.1.2`, `Dynamic FPS 3.11.11`, `Reese's Sodium Options 2.2.9`, `Sodium Extra 0.9.10`, `Cloth Config 26.4.173`, `Fast IP Ping 1.0.13`.

---

## Official Phase 5 Release Benchmarks (`IJWFPS 4.0.0`)

All figures below were collected during the Phase 5 release validation of `4.0.0+mc26.4.1` under identical isolated conditions.

### Steady-State Client FPS — Average (`1% Low` · `Warm-Up Min`)

| Track | Workload | Vanilla *(n = 3)* | Best Stack `- IJWFPS` *(n = 5)* | Best Stack `+ IJWFPS 4.0.0` *(n = 5)* | Gain vs Stack *(95% KJ CI)* | Gain vs Vanilla | 1% Low (`Stack → V4`) | Render Alloc & GC (`Stack → V4`) |
|---|---|---:|---:|---:|---|---:|---|---|
| **`W4_text_f3`** | Dense Text & F3 HUD | `167.5` (`72.8` · `22.3`) | `182.5` (`72.3` · `15.0`) | **`422.3`** (`134.4` · `15.6`) | **`+131.3%`** `[+121.9%, +139.5%]` | `+152.1%` | `72.3 → 134.4` (`+86.0%`) | `1,641.6 → 547.1 MiB/s` (`-66.7%`) · GC `146.2 → 76.4 ms` (`-47.7%`) |
| **`W2_entities`** | Dense Entities | `213.6` (`89.0` · `24.3`) | `321.6` (`111.5` · `18.0`) | **`515.8`** (`165.6` · `21.6`) | **`+60.4%`** `[+50.3%, +69.9%]` | `+141.5%` | `111.5 → 165.6` (`+48.5%`) | `490.1 → 391.5 MiB/s` (`-20.1%`) · GC `66.0 → 60.4 ms` |
| **`W3_particles_active`** | Active Particles | `1,057.0` (`192.6` · `35.0`) | `1,235.8` (`215.5` · `23.5`) | **`1,888.9`** (`320.9` · `23.7`) | **`+52.8%`** `[+50.2%, +55.8%]` | `+78.7%` | `215.5 → 320.9` (`+48.9%`) | `432.5 → 138.8 MiB/s` (`-67.9%`) · GC `73.4 → 42.2 ms` (`-42.5%`) |
| **`W4_gui_tooltip`** | Dense GUI & Tooltips | `417.8` (`125.3` · `31.0`) | `638.9` (`151.6` · `21.7`) | **`944.5`** (`248.6` · `25.9`) | **`+47.8%`** `[+41.7%, +54.3%]` | `+126.1%` | `151.6 → 248.6` (`+64.0%`) | `448.2 → 344.7 MiB/s` (`-23.1%`) · GC `74.2 → 58.4 ms` |
| **`W1_draw`** | Dense Base Draw | `476.8` (`137.8` · `23.7`) | `746.8` (`168.1` · `28.3`) | **`1,091.3`** (`278.1` · `27.8`) | **`+46.1%`** `[+41.7%, +50.7%]` | `+128.9%` | `168.1 → 278.1` (`+65.4%`) | `443.6 → 334.0 MiB/s` (`-24.7%`) · GC `79.0 → 44.2 ms` (`-44.1%`) |
| **`W13_anim_audio`** *(n=3)* | Animated Sprites & Audio | — | `1,383.1` (`229.3`) | **`1,906.9`** (`310.8`) | **`+37.9%`** `[+31.5%, +43.2%]` | — | `229.3 → 310.8` (`+35.6%`) | `242.3 → 206.3 MiB/s` (`-14.9%`) · GC `49.0 → 48.0 ms` |
| **`W6_mesh_r5`** | Biome-Blend Meshing (`r=5`) | `1,197.5` (`126.2` · `34.4`) | `1,714.1` (`245.7` · `24.9`) | **`1,913.2`** (`311.3` · `24.3`) | **`+11.6%`** *(mesh `-29.3%`)* | `+59.8%` | `245.7 → 311.3` (`+26.7%`) | `ChunkBuilderMeshingTask.execute`: **`1,577.7 → 1,115.3 µs/section`** (`+41.5%` throughput) · GC `98.6 → 65.0 ms` (`-34.1%`) |
| **`W7_flight`** *(n=3)* | Fast Flight / Streaming | — | `1,794.3` (`337.1`) | **`1,881.0`** (`361.7`) | **`+4.8%`** `[+3.2%, +6.4%]` | — | `337.1 → 361.7` (`+7.3%`) | GC `106.3 → 96.0 ms` |

### Server Tick, Worldgen, Lighting, Palettes & Asset Reload (`n = 5` Interleaved)

| Track | Primary Metric | Vanilla *(n = 3)* | Best Stack `- IJWFPS` | Best Stack `+ IJWFPS 4.0.0` | Gain vs Stack *(95% KJ CI)* | Gain vs Vanilla | Additional Measured Highlights |
|---|---|---:|---:|---:|---|---:|---|
| **`W8_entities_srv`** | Server AI & Physics MSPT | `27.78 ms` | `16.91 ms` | **`13.80 ms`** | **`-18.4%`** `[+14.3%, +22.2%]` | **`-50.3%`** | p95 `21.32 → 16.68 ms` (`-21.8%`), server alloc `-21.9%`, GC `-24.1%` |
| **`W11_worldgen`** | Worldgen (`256` OW + `64` Nether) | `16.07 ms/chunk` | `15.83 ms/chunk` | **`13.85 ms/chunk`** | **`-12.5%`** `[+11.8%, +13.2%]` | **`-13.8%`** | CoV `0.7% / 0.6%`; 100% bit-exact 3-dim `SHA-256` |
| **`W10_lighting`** | Lighting Cascade (`RD=12`) | `727.5 ms` | `705.4 ms` | **`672.0 ms`** | **`-4.7%`** `[+2.8%, +6.7%]` | **`-7.6%`** | MSPT `11.41 → 11.17 ms`, GC `6.8 → 4.2 ms` (`-38.2%`) |
| **`W9_redstone`** | `4M` `PalettedContainer.get()` | `193.1 ms` | `171.5 ms` | **`148.7 ms`** | **`-13.3%`** | **`-23.0%`** | MSPT flat (`5.44 → 5.45 ms`), GC `9.8 → 8.2 ms` |
| **`W12_startup_reload`** | Resource Reload (`F3 + T`) | `603.1 ms` | `626.7 ms` *(r0: `700.4`)* | **`612.6 ms`** *(r0: `655.6`)* | `-2.3%` *(r0: **`-6.4%`**)* | — | Reload alloc **`207.6 → 164.6 MiB` (`-20.7%`)**, worker CPU **`-23.3%`** |

### Standalone Vanilla-Only Stability Check (`0` Companion Mods)

Tested on pure Vanilla + `IJWFPS 4.0.0` (with all `6` vanilla fallback features active):
- `W1_draw`: **`605.0 FPS`** · `W2_entities`: **`330.4 FPS`** · `W4_text_f3`: **`358.2 FPS`** · `W11_worldgen`: **`13.545 ms/chunk`** · `W12_startup_reload`: **`547.95 ms`** (`poseValid=true`, `0.00000` drift, `0` errors).

---

## Side-by-Side Showcase Capture (`README` GIF Telemetry)

<p align="center">
  <img src="https://raw.githubusercontent.com/hihumanzone/ijwfps/main/assets/performance_comparison.gif" alt="Side-by-side Minecraft gameplay comparison: Without IJWFPS vs With IJWFPS 4.0.0" width="100%" />
</p>

### Showcase World & Recording Conditions
- **Natural-terrain Overworld valley (`sunflower_plains`):** Both runs load a fresh copy of the identical pre-built snapshot at `(1792.5, 83.5, 610.0)` facing south (`yaw 0.0°`, `pitch 17.0°`), warm up idle for `18 s` + `3.5 s` with native `F3 + 2` active, then execute an identical `12.2 s` scripted showcase path:
  1. **Village, Signs & Entities (`0.0–3.0 s`):** Cottages, striped market stalls, fountain, `58` glowing multi-line colored wall signs, `24` lecterns, `24` glow item frames, and `116` persistent mobs.
  2. **Conservatory & Particles (`3.0–5.7 s`):** Stained-glass botanical conservatory, `4` colored beacons, `64` chests, `48` banners, `72` armored armor stands, `36` signal campfires & soul campfires, and `33` hanging spore blossoms.
  3. **Redstone & Lighting (`5.7–7.8 s`):** `4` observer-repeater wave banks driving `48` sticky pistons, `96` flashing redstone lamps, and `12` racing minecarts on dual powered-rail loops.
  4. **Inventory & Tooltip UI (`7.8–9.6 s`):** Creative inventory opened over the overlook hovering an enchanted Cyan Shulker Box (`5`-item multi-line tooltip alongside `45` 3D block icons and `F3 + 2`).
  5. **New Terrain & Chunks (`9.6–12.2 s`):** Sprint-flight out over untouched natural hills, lakes, and freshly generating/meshing ungenerated chunks.
- **Measurement Tools:** Unmodified `60 FPS` QuickSync hardware capture on Intel iGPU (synchronized to the exact UI-open frame), zero-allocation render-loop `-javaagent` timing tap (`FrameTap`), JFR (`settings=default`), `-Xlog:gc`, and `nvidia-smi` (`5 Hz`).

### Overall Showcase Telemetry (`12.25 s` Window)

| Metric | Without IJWFPS (`16` Mods) | With IJWFPS (`+ IJWFPS 4.0.0`) | Difference |
|---|---:|---:|---:|
| **Rendered Frames** | `5,501` | **`6,778`** | **`+1,277` frames (`+23.2%`)** |
| **Average FPS** *(FrameTap / JFR `ClientFps`)* | `448.5` *(JFR `395.2`)* | **`553.5`** *(JFR **`497.9`**)* | **`+23.4%`** *(JFR `+26.0%`)* |
| **Median (`P50`) FPS** | `628.1` | **`723.0`** | **`+15.1%`** |
| **1% Low FPS** *(worst 1% frames)* | `82.7` | **`97.9`** | **`+18.4%`** |
| **0.1% Low FPS** *(worst 0.1% frames)* | `31.8` | **`37.9`** | **`+19.2%`** |
| **Mean Frame Time** | `2.230 ms` | **`1.807 ms`** | **`-19.0%`** |
| **P95 / P99 Frame Time** | `5.168 ms` / `7.968 ms` | **`3.860 ms`** / **`5.899 ms`** | **`-25.3%`** / **`-26.0%`** |
| **Frame-Time Jitter (Stdev)** | `2.091 ms` | **`1.571 ms`** | **`-24.9%`** |
| **Slow Frames (`> 4 ms`)** | `11.23%` | **`4.47%`** | **`-60.2%` fewer spikes** |
| **Total Allocation Rate** *(all threads, JFR)* | `784.4 MiB/s` (`10,169.7 MiB`) | **`679.7 MiB/s`** (`8,799.7 MiB`) | **`-13.3%`** (`-104.7 MiB/s`) |
| **Render Thread Allocation Rate** *(JFR)* | `550.7 MiB/s` | **`478.6 MiB/s`** | **`-13.1%`** |
| **Young GC Cycles / Total STW Pause** *(JFR)* | `28` young / `228.85 ms` | **`23`** young / **`202.24 ms`** | **`-17.9%`** GCs / **`-11.6%`** pause |
| **Integrated Server MSPT** *(JFR)* | `6.40 ms` *(max `7.52 ms`)* | **`6.17 ms`** *(max `7.08 ms`)* | **`-3.6%`** |
| **JVM CPU Utilization** *(JFR)* | `18.30%` | **`16.85%`** | **`-7.9%` less CPU** |
| **GPU Utilization** *(`nvidia-smi`)* | `28.4%` *(avg `580 MiB` VRAM)* | **`32.9%`** *(avg `578 MiB` VRAM)* | **`+4.5 pp` better fed** |

### Showcase Per-Zone Breakdown — Average FPS (`1%` Low)

| Showcase Zone | Without IJWFPS | With IJWFPS | Gain |
|---|---:|---:|---:|
| **Village, Glowing Signs & Entities** (`0.0–3.0 s`) | `214.9` (`68.6`) | **`292.7`** (`71.8`) | **`+36.2%`** |
| **Conservatory, Armor Stands & Particles** (`3.0–5.7 s`) | `311.0` (`88.1`) | **`438.6`** (`114.4`) | **`+41.0%`** |
| **Active Redstone, Lamps & Minecarts** (`5.7–7.8 s`) | `546.3` (`127.1`) | **`660.4`** (`147.2`) | **`+20.9%`** |
| **Inventory & Enchanted Tooltip UI** (`7.8–9.6 s`) | `530.4` (`54.8`) | **`623.1`** (`69.0`) | **`+17.5%`** |
| **New Terrain & Streaming Chunks** (`9.6–12.2 s`) | `718.5` (`154.7`) | **`834.5`** (`167.6`) | **`+16.1%`** |
