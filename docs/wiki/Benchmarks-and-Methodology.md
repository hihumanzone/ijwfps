# Benchmarks & Methodology

Every performance claim for **IJWFPS `5.0.1`** comes from real, automated, randomized paired-block benchmarks run in an isolated test instance with fresh default settings on AC power. Nothing is extrapolated or estimated.

---

## Test Environment & Methodology (`5.0.1`)

- **High-End Tier (`Tier-H`):** Intel Core Ultra 7 255HX (`20` logical CPUs) · NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan `1.4.357` / driver `621.47`) · `4096 MiB` heap.
- **Low-End Constrained Tier (`Tier-L`):** Pinned to `4` Efficiency cores (`0x3C`, `-XX:ActiveProcessorCount=4`) · Integrated `Intel(R) Graphics` (Vulkan, forced via `VK_LOADER_DRIVERS_SELECT=*igvk*`) · `2048 MiB` heap (matching Minecraft `26.4.1`'s `8 GB` system RAM default).
- **Dual-GC Coverage:**
  - **`ZGC_OFFICIAL` (Mojang `26.4.1` Default):** Java `25.0.1` with `-XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -XX:+UseStringDeduplication`.
  - **`G1_LEGACY` (Third-Party Launcher Fallback):** Java `25.0.1` with `-XX:+UseG1GC`.
- **Game Settings:** Fresh `options.txt` (`version:5141`) per trial, `1280×720` windowed, VSync **OFF**, uncapped FPS (`maxFps: 260`), default Render Distance `12` and Simulation Distance `12`, `Dynamic FPS` disabled, AC power verified (`BatteryStatus=2`), idle machine, sequential single-process runs.
- **Statistical Analysis:** Randomized paired cold-start blocks (`n = 3` per config across `STACK_NO_IJW`, `STACK_400`, and `STACK_500`, `126/126` launches passed with `0` crashes and `0` ZGC stalls), reported **millisecond-first** (`ftMeanMs`, `P99`, hitches `>16.7ms`/`>33.3ms`, `msptAvg`, `msPerChunk`, `reloadAvgMs`) with paired block `t`-tests, Holm-Bonferroni correction, Schuirmann TOST (`±2.0%`), PresentMon GPU-busy classification, plus a **24-run Resolution-IV Folded Plackett–Burman** interaction screen across all `10` new V5 features.
- **Companion Stack Tested (`17` Companion Mods):** `Fabric API 0.170.1`, `Sodium 0.9.4`, `Iris 1.12.5`, `Lithium 0.27.1`, `ModernFix 5.29.1-build.2`, `FerriteCore 9.0.0`, `ImmediatelyFast 1.18.1`, `Entity Culling 1.12.3`, `MoreCulling 1.10.0-beta.1`, `Better Block Entities 1.5.1`, `BadOptimizations 3.0.2`, `Cull Leaves 4.1.2`, `Dynamic FPS 3.11.11`, `Reese's Sodium Options 2.2.9`, `Sodium Extra 0.9.10`, `Cloth Config 26.4.173`, `Fast IP Ping 1.0.13`.

---

## Official Release Benchmarks (`IJWFPS 5.0.1+mc26.4.1`)

*(All tracks affected by removing `V5-RFC-015` and fixing `SodiumEntityCuboidBatchEmitter` C2 inlining — `Tier-H W1/W2`, `Tier-L ZGC W2`, `Tier-L G1 W2`, `DXGI Present`, `OIT=ON`, `Vanilla-Only W1/W2`, and the README showcase capture — were freshly re-measured on `5.0.1+mc26.4.1`; untouched non-entity tracks carry over from Phase 5B on the identical test stack and hardware.)*

### 1. Tier-H `ZGC_OFFICIAL` (RTX 5070 Laptop GPU, 20 CPUs, 4 GB ZGC Heap)

| Track | Workload | Stack `- IJWFPS` | `IJWFPS 4.0.0` | **`IJWFPS 5.0.1`** | `5.0.1` vs Stack (`95% CI`) | `5.0.1` vs `4.0.0` | FPS (`No IJW → 4.0 → 5.0.1`) | P99 (`No IJW → 5.0.1`) |
|---|---|---:|---:|---:|---|---|---|---:|
| **`W4_text_f3`** | Dense Text & F3 HUD | `6.459 ms` | `2.279 ms` | **`1.595 ms`** | **`-75.30%`** `[-80.1%, -70.5%]` (`WIN_99`) | **`-30.01%`** (`WIN_95`) | `154.8 → 438.7 → 626.8` | `9.88 → 3.43 ms` (`-65.3%`) |
| **`W2_entities`** | Dense Entities | `3.246 ms` | `1.892 ms` | **`1.754 ms`** | **`-45.96%`** `[-55.4%, -36.6%]` (`WIN_99`) | `-7.29%` (`P99 -20.4%`) | `308.1 → 528.5 → 570.0` | `6.72 → 3.50 ms` (`-47.9%`) |
| **`W1_draw`** | Dense Base Draw | `1.422 ms` | `0.988 ms` | **`0.958 ms`** | **`-32.63%`** `[-49.6%, -15.7%]` (`WIN_95`) | `-3.05%` (`P99 -5.8%`) | `703.1 → 1,011.8 → 1,043.6` | `4.30 → 2.57 ms` (`-40.1%`) |
| **`W3_particles_active`** | Active Particles | `0.940 ms` | `0.619 ms` | **`0.611 ms`** | **`-35.00%`** `[-49.1%, -20.9%]` (`WIN_99`) | `-1.31%` | `1,064.2 → 1,615.8 → 1,637.2` | `3.93 → 2.51 ms` (`-36.2%`) |
| **`W7_flight`** | Fast Flight / Streaming | `0.708 ms` | `0.670 ms` | **`0.669 ms`** | **`-5.51%`** `[-6.5%, -4.5%]` (`WIN_99`) | `-0.21%` (`EQUIV ±2%`) | `1,412.8 → 1,492.1 → 1,495.2` | `1.83 → 1.53 ms` (`-16.4%`) |

### 2. Tier-L `ZGC_OFFICIAL` (4 E-Cores, Intel iGPU, 2 GB ZGC Heap, `0` ZGC Stalls)

| Track | Metric | Stack `- IJWFPS` | `IJWFPS 4.0.0` | **`IJWFPS 5.0.1`** | `5.0.1` vs Stack | `5.0.1` vs `4.0.0` | P99 (`No IJW → 5.0.1`) | Hitches `>16.7 / >33.3 ms` |
|---|---|---:|---:|---:|---|---|---:|---|
| **`W4_text_f3`** | `ftMeanMs` | `9.634 ms` (`103.8 FPS`) | `5.861 ms` (`170.6 FPS`) | **`5.273 ms`** (**`189.6 FPS`**) | **`-45.27%`** (`WIN_99`) | **`-10.03%`** (`WIN_95`) | `25.23 → 9.89 ms` (**`-60.8%`**) | `138/12 → 5/0` (**`-96%` / `-100%`**) |
| **`W2_entities`** | `ftMeanMs` | `7.856 ms` (`127.3 FPS`) | `7.270 ms` (`137.5 FPS`) | **`7.118 ms`** (**`140.5 FPS`**) | **`-9.39%`** (`WIN_99`) | `-2.09%` (`P99 -7.9%`) | `15.76 → 13.08 ms` (**`-17.0%`**) | `33/4 → 11/0` (**`-67%` / `-100%`**) |
| **`W7_flight`** | `ftMeanMs` | `7.368 ms` (`135.7 FPS`) | `8.412 ms` (`118.9 FPS`) | **`7.894 ms`** (`126.7 FPS`) | `+7.14%` (`p=0.305`, NS) | `-6.16%` (`p=0.403`, NS) | `15.96 → 14.99 ms` (**`-6.1%`**) | `40/1 → 26/7` (`-35% >16.7ms`) |
| **`W12_startup_reload`** | `reloadAvgMs` | `1,235.0 ms` | `1,118.4 ms` | **`999.8 ms`** | **`-19.04%`** | **`-10.60%`** | Cold boot: `17.04s → 16.75s` | — |

### 3. Tier-L `G1_LEGACY` (4 E-Cores, Intel iGPU, 2 GB G1GC Heap)

| Track | Stack `- IJWFPS` | `IJWFPS 4.0.0` | **`IJWFPS 5.0.1`** | `5.0.1` vs Stack | `5.0.1` vs `4.0.0` | P99 (`No IJW → 5.0.1`) | Hitches `>16.7 / >33.3 ms` |
|---|---:|---:|---:|---|---|---:|---|
| **`W2_entities`** | `8.212 ms` (`121.8 FPS`) | `7.597 ms` (`131.6 FPS`) | **`7.338 ms`** (**`136.3 FPS`**) | **`-10.64%`** (`WIN_95`) | **`-3.41%`** (`WIN_95`) | `25.62 → 16.93 ms` (**`-33.9%`**) | `135/21 → 47/3` (**`-65%` / `-86%`**) |
| **`W7_flight`** | `7.214 ms` (`138.6 FPS`) | `7.769 ms` (`128.7 FPS`) | **`7.514 ms`** (`133.1 FPS`) | `+4.16%` (`p=0.147`, NS) | **`-3.27%`** (`WIN_95`) | `19.83 → 16.58 ms` (**`-16.4%`**) | `80/14 → 47/3` (**`-41%` / `-79%`**) |

### 4. Server Tick, Worldgen & Lighting (`ZGC_OFFICIAL`, `0` ZGC Stalls)

| Track | Primary Metric | Stack `- IJWFPS` | `IJWFPS 4.0.0` | **`IJWFPS 5.0.1`** | `5.0.1` vs Stack | `5.0.1` vs `4.0.0` |
|---|---|---:|---:|---:|---|---|
| **`W8_entities_srv`** | Server AI & Physics MSPT | `20.223 ms` | `17.659 ms` | **`17.624 ms`** | **`-12.85%`** (`WIN_99`) | `-0.20%` (`EQUIV ±2%`) |
| **`W11_worldgen`** | Worldgen (`256` OW + `64` Nether) | `16.003 ms/chunk` | `14.025 ms/chunk` | **`13.989 ms/chunk`** | **`-12.58%`** (`WIN_99`) | `-0.25%` |
| **`W10_lighting`** | Lighting Cascade (`RD=12`) | `12.018 ms` | `11.448 ms` | **`11.523 ms`** | `-4.13%` (`p=0.091`) | `+0.65%` |

*(Chunk meshing per-section timing from V4 M3/Phase 5 on `W6_mesh_r5`: `ChunkBuilderMeshingTask.execute` `1,577.7 → 1,115.3 µs/section`, `-29.3%` / `+41.5%` throughput.)*

---

## Compatibility Matrix, Plackett–Burman Screen & 2-Hour Endurance Soak

### Pairwise Compatibility Matrix (`Tier-H ZGC`, RTX 5070)

| Mode | Track | Baseline → Candidate | Improvement | FPS | P99 (ms) |
|---|---|---:|---:|---:|---:|
| **DXGI Present ON** (`4.0.0 → 5.0.1`) | `W2_entities` | `2.193 → 1.816 ms` | **`-17.19%`** | `456.0 → 550.7` | `4.41 → 3.59` (`-18.5%`) |
| **OIT = ON** (`4.0.0 → 5.0.1`) | `W2_entities` | `1.807 → 1.605 ms` | **`-11.17%`** | `553.5 → 623.1` | `3.94 → 3.45` (`-12.4%`) |
| **Standalone Vanilla-Only** (`VANILLA → +5.0.1`) | `W1_draw` | `2.287 → 1.602 ms` | **`-29.94%`** | `437.3 → 624.2` | `6.10 → 4.36` (`-28.4%`) |
| **Standalone Vanilla-Only** (`VANILLA → +5.0.1`) | `W2_entities` | `4.687 → 3.141 ms` | **`-32.99%`** | `213.3 → 318.4` | `9.76 → 6.15` (`-37.0%`) |
| **Standalone Vanilla-Only** (`VANILLA → +5.0.1`) | `W4_text_f3` | `6.503 → 2.085 ms` | **`-67.93%`** (`WIN_95`) | `153.8 → 479.6` | `11.90 → 4.47` (`-62.5%`) |

### 24-Run Folded Plackett–Burman Interaction Screen (`Tier-L ZGC W2_entities`)
- All V5 features screened jointly across `24` Resolution-IV folded runs (`Lenth PSE = 0.0553 ms`) with **zero negative interactions** (`threading.core_priority_arbiter` was the strongest positive low-core main effect at `-0.4945 ms`, `t = -8.94`; `V5-RFC-015` was later retired in `5.0.1` due to coplanar villager z-fighting).

### Reload Torture & 2-Hour Endurance Soak (`Tier-L ZGC`)
- **Reload Torture:** `10 / 10` independent cold load/unload cycles × `2` live `F3 + T` reloads (`20 / 20` reloads passed, `0` contract failures, `0` leftover crash sentinels).
- **2-Hour Endurance Soak (`7,247.4 s` continuous `512`-block circular orbit, `2 GiB` ZGC heap, `4` E-cores, Intel iGPU):**
  - Sustained **`140.4 FPS`** (`7.12 ms` mean, `15.54 ms` P99, `19.00 ms` P99.9, `4.03 ms` MSPT) across ~`54` full chunk load/unload orbits.
  - Steady-state memory (`t >= 10 min`, `221` samples): `PrivateMemorySize64` **`1,521.9 → 1,503.3 MiB`** (`+1.77 MiB/hr`; post-3-min slope `-3.88 MiB/hr`), `WorkingSet64` `3,054.6 → 2,967.4 MiB`, `Handles` `2,211 → 2,221` (`-0.36/hr`), `Threads` `62 → 63` (`-0.25/hr`) — **zero memory, handle, or thread leaks** (and `5.0.1` removes `V5-RFC-015`'s VRAM atlas/ring, reducing native/VRAM footprint even further).

---

## Side-by-Side Showcase Capture (`README` GIF Telemetry — `IJWFPS 5.0.1`)

<p align="center">
  <img src="https://raw.githubusercontent.com/hihumanzone/ijwfps/main/assets/performance_comparison.gif" alt="Side-by-side Minecraft gameplay comparison: Without IJWFPS (17 Companion Mods) vs With IJWFPS (+ IJWFPS 5.0.1)" width="100%" />
</p>

Recorded on the 5-zone natural-terrain Overworld valley showcase (`1280×720`, VSync OFF, `RD=12`, `ZGC_OFFICIAL` `4096 MiB` heap, identical `12.2 s` scripted path captured at `60 FPS` QuickSync with zero-allocation `FrameTap` timing, JFR, and `nvidia-smi`):

| Metric | Without IJWFPS (`17` Mods) | With IJWFPS (`+ IJWFPS 5.0.1`) | Difference |
|---|---:|---:|---:|
| **Rendered Frames (`12.2 s`)** | `4,684` | **`6,059`** | **`+1,375` frames (`+29.4%`)** |
| **Average FPS** *(FrameTap / JFR `ClientFps`)* | `382.6` *(JFR `332.7`)* | **`494.8`** *(JFR **`448.8`**)* | **`+29.3%`** *(JFR `+34.9%`)* |
| **Median (`P50`) FPS** | `518.0` | **`616.4`** | **`+19.0%`** |
| **1% Low FPS** | `82.8` | **`110.2`** | **`+33.1%`** |
| **0.1% Low FPS** | `29.7` | **`38.0`** | **`+27.9%`** |
| **Mean Frame Time** | `2.614 ms` | **`2.021 ms`** | **`-22.7%`** |
| **P95 / P99 Frame Time** | `5.899 ms` / `8.371 ms` | **`4.197 ms` / `5.947 ms`** | **`-28.9%` / `-29.0%`** |
| **Slow Frames (`> 4 ms`)** | `17.51%` | **`6.14%`** | **`-64.9%` fewer spikes** |
| **Total Allocation Rate** *(all threads, JFR)* | `835.8 MiB/s` | **`719.0 MiB/s`** | **`-14.0%`** |
| **ZGC Allocation Stalls / Pause** *(JFR)* | `0` stalls / `0.18 ms` | **`0` stalls / `0.12 ms`** | **`-33.3%` pause** |
| **VRAM Usage** *(`nvidia-smi`)* | `778.7 MiB` | **`640.1 MiB`** | **`-17.8%` VRAM** |
| **JVM CPU / GPU Utilization** | `16.4%` CPU · `27.7%` GPU | **`16.6%` CPU · `34.3%` GPU** | **`+6.6 pp` GPU fed** |

### Showcase Per-Zone Breakdown — Average FPS (`1%` Low)

| Showcase Zone | Without IJWFPS | With IJWFPS `5.0.1` | Gain |
|---|---:|---:|---:|
| **Village, Glowing Signs & Entities** (`0.0–3.0 s`) | `192.1` (`58.9`) | **`267.0`** (`80.4`) | **`+39.0%`** |
| **Conservatory, Armor Stands & Particles** (`3.0–5.7 s`) | `269.9` (`101.0`) | **`395.0`** (`148.0`) | **`+46.4%`** |
| **Active Redstone, Lamps & Minecarts** (`5.7–7.8 s`) | `451.7` (`113.4`) | **`591.7`** (`196.4`) | **`+31.0%`** |
| **Inventory & Enchanted Tooltip UI** (`7.8–9.6 s`) | `442.8` (`56.9`) | **`543.1`** (`68.1`) | **`+22.7%`** |
| **New Terrain & Streaming Chunks** (`9.6–12.2 s`) | `617.8` (`159.9`) | **`745.3`** (`238.1`) | **`+20.6%`** |
