# IJWFPS V3 Release Benchmark Report

Measured across **3 cold-start trials per configuration** (`9` trials per track, `27` runs total) in isolated default-settings test instances (`IjwfpsV3Study` + local dedicated server on `127.0.0.1:25569`) with a fresh `options.txt` (`1280x720`, VSync OFF, Render/Simulation Distance `12`, default mod configs). Personal launcher instances and worlds were untouched.

## Test Environment

- **CPU:** Intel Core Ultra 7 255HX
- **GPU / Driver:** NVIDIA GeForce RTX 5070 Laptop GPU (Vulkan 1.4.357, driver 621.47)
- **Java:** Temurin 25 (`-Xms512m -Xmx4096m -XX:+UseG1GC`)
- **Companion Stack (`stack_no_ijwfps`):** `Fabric API`, `Sodium`, `Lithium`, `ModernFix`, `FerriteCore`, `ImmediatelyFast`, `EntityCulling`, `MoreCulling`, `Better Block Entities`, `BadOptimizations`, `Cull Leaves`, `Dynamic FPS`, `Reese's Sodium Options`, `Sodium Extra`, `Fast IP Ping`, `Scoreboard Scale`, `Cloth Config`.

## 1. Warm-up & Startup Metrics (Reported Separately)

| Scenario | Metric | Vanilla | Companion Stack (`- IJWFPS`) | Companion Stack + IJWFPS V3 | V3 vs Stack |
|---|---|---:|---:|---:|---:|
| Title Ready (`tour`) | Latency | `11106.33 ms` | `12086.33 ms` | **`11987.33 ms`** | **`-0.8%`** |
| World Create First Frame (`boot_worldgen`) | Latency | `4829.42 ms` | `7832.06 ms` | **`7909.34 ms`** | **`+1.0%`** |
| Join -> Chunks Ready (`tour`) | Latency | `1.20 s` | `1.45 s` | **`1.34 s`** | **`-7.6%`** |
| Overworld -> Nether Switch (`tour`) | Latency | `31.27 ms` | `67.00 ms` | **`53.83 ms`** | **`-19.7%`** |
| Nether -> End Switch (`tour`) | Latency | `51.70 ms` | `49.92 ms` | **`50.02 ms`** | **`+0.2%`** |
| End -> Overworld Switch (`tour`) | Latency | `54.88 ms` | `54.17 ms` | **`50.19 ms`** | **`-7.3%`** |
| Overworld -> Nether Switch (`mp_client`) | Latency | `35.31 ms` | `82.30 ms` | **`53.06 ms`** | **`-35.5%`** |
| `boot_worldgen.world_create_warmup` | Avg FPS | `1330.6` | `1191.0` | **`1477.3`** | **`+24.0%`** |
| `boot_worldgen.world_create_warmup` | 1% Low FPS | `59.7` | `31.7` | **`38.5`** | **`+21.5%`** |
| `boot_worldgen.world_create_warmup` | Min FPS | `0.4` | `0.4` | `0.5` | `+4.6%` |
| `boot_worldgen.world_create_warmup` | Render Alloc | `314.9 MB/s` | `128.7 MB/s` | **`144.7 MB/s`** | **`+12.5%`** |
| `tour.warmup` | Avg FPS | `505.9` | `713.0` | **`909.5`** | **`+27.5%`** |
| `tour.warmup` | 1% Low FPS | `85.5` | `82.5` | **`94.0`** | **`+14.0%`** |
| `tour.warmup` | Min FPS | `3.3` | `3.5` | `3.1` | `-12.5%` |
| `tour.warmup` | Render Alloc | `489.8 MB/s` | `322.1 MB/s` | **`155.5 MB/s`** | **`-51.7%`** |
| `mp_client.mp_warmup` | Avg FPS | `452.0` | `649.3` | **`849.6`** | **`+30.9%`** |
| `mp_client.mp_warmup` | 1% Low FPS | `61.8` | `59.7` | **`71.0`** | **`+18.9%`** |
| `mp_client.mp_warmup` | Min FPS | `3.2` | `3.7` | `3.5` | `-4.1%` |
| `mp_client.mp_warmup` | Render Alloc | `430.8 MB/s` | `307.8 MB/s` | **`157.2 MB/s`** | **`-48.9%`** |

## 2. Steady-State Singleplayer Benchmarks (`boot_worldgen` & `tour`)

| Stage | Vanilla Avg (1% Low) | Stack (`- IJWFPS`) Avg (1% Low) | Stack + V3 Avg (1% Low) | V3 vs Stack | V3 vs Vanilla | Blit/Submit (Stack -> V3) | Render Alloc (Stack -> V3) |
|---|---:|---:|---:|---:|---:|---:|---:|
| `world_create_steady` | `1,910.2` (`545.5`) | `2,225.8` (`589.0`) | **`2,714.2`** (**`595.8`**) | **`+21.9%`** | **`1.42x`** | `0.174` -> **`0.059 ms`** | `181.5` -> **`209.1 MB/s`** |
| `walk_explore` | `2,240.4` (`336.4`) | `2,242.2` (`330.3`) | **`3,080.5`** (**`404.4`**) | **`+37.4%`** | **`1.37x`** | `0.139` -> **`0.058 ms`** | `182.1` -> **`225.2 MB/s`** |
| `fly_explore` | `1,677.6` (`289.3`) | `1,947.9` (`358.4`) | **`2,248.7`** (**`400.2`**) | **`+15.4%`** | **`1.34x`** | `0.214` -> **`0.062 ms`** | `149.1` -> **`149.7 MB/s`** |
| `fast_travel` | `1,560.8` (`177.0`) | `1,805.0` (`241.4`) | **`2,251.9`** (**`301.8`**) | **`+24.8%`** | **`1.44x`** | `0.206` -> **`0.066 ms`** | `176.7` -> **`177.7 MB/s`** |
| `break_place_blocks` | `2,322.1` (`350.3`) | `2,321.6` (`363.0`) | **`3,163.9`** (**`427.8`**) | **`+36.3%`** | **`1.36x`** | `0.148` -> **`0.058 ms`** | `166.9` -> **`194.7 MB/s`** |
| `combat_mobs` | `1,478.2` (`254.5`) | `1,676.8` (`288.9`) | **`1,778.4`** (**`300.9`**) | **`+6.1%`** | **`1.20x`** | `0.100` -> **`0.064 ms`** | `265.5` -> **`270.6 MB/s`** |
| `village_passthrough` | `757.1` (`192.4`) | `1,230.5` (`300.8`) | **`1,466.2`** (**`323.7`**) | **`+19.2%`** | **`1.94x`** | `0.100` -> **`0.060 ms`** | `283.1` -> **`241.5 MB/s`** |
| `redstone_pistons` | `1,775.9` (`391.6`) | `2,130.3` (`488.8`) | **`2,717.7`** (**`492.0`**) | **`+27.6%`** | **`1.53x`** | `0.144` -> **`0.058 ms`** | `152.4` -> **`184.0 MB/s`** |
| `dimension_change` | `1,625.7` (`224.9`) | `1,963.4` (`322.9`) | **`2,626.3`** (**`393.1`**) | **`+33.8%`** | **`1.62x`** | `0.146` -> **`0.060 ms`** | `236.8` -> **`205.2 MB/s`** |
| `menus_inventory` | `437.3` (`156.1`) | `651.2` (`211.0`) | **`810.7`** (**`228.4`**) | **`+24.5%`** | **`1.85x`** | `0.104` -> **`0.087 ms`** | `460.9` -> **`307.3 MB/s`** |

## 3. Steady-State Multiplayer Client (`mp_client`)

| Stage | Vanilla Avg (1% Low) | Stack (`- IJWFPS`) Avg (1% Low) | Stack + V3 Avg (1% Low) | V3 vs Stack | V3 vs Vanilla | Blit/Submit (Stack -> V3) |
|---|---:|---:|---:|---:|---:|---:|
| `mp_fly_explore` | `1,591.5` (`225.9`) | `1,818.4` (`281.1`) | **`2,150.2`** (**`309.4`**) | **`+18.2%`** | **`1.35x`** | `0.209` -> **`0.065 ms`** |
| `mp_fast_travel` | `1,593.9` (`215.0`) | `1,860.6` (`288.5`) | **`2,334.2`** (**`332.8`**) | **`+25.5%`** | **`1.46x`** | `0.194` -> **`0.067 ms`** |
| `mp_break_place` | `2,320.9` (`347.8`) | `2,208.3` (`336.2`) | **`3,043.3`** (**`382.2`**) | **`+37.8%`** | **`1.31x`** | `0.149` -> **`0.060 ms`** |
| `mp_redstone` | `1,876.8` (`394.8`) | `2,203.5` (`472.5`) | **`2,808.2`** (**`504.6`**) | **`+27.4%`** | **`1.50x`** | `0.162` -> **`0.059 ms`** |
| `mp_dimension_nether` | `1,988.5` (`374.7`) | `2,610.2` (`450.7`) | **`3,322.2`** (**`503.9`**) | **`+27.3%`** | **`1.67x`** | `0.180` -> **`0.056 ms`** |

## 4. Dedicated Server Tick Time & JFR Telemetry (`mp_server` & `tour`)

| Metric (`mp_server`, 3-trial mean) | Vanilla | Companion Stack (`- IJWFPS`) | Companion Stack + IJWFPS V3 | V3 vs Stack |
|---|---:|---:|---:|---:|
| Mean MSPT | `7.383 ms` | `6.020 ms` | **`5.808 ms`** | **`-3.5%`** |
| P95 MSPT | `15.800 ms` | `12.441 ms` | **`11.703 ms`** | **`-5.9%`** |
| P99 MSPT | `29.625 ms` | `25.188 ms` | **`23.803 ms`** | **`-5.5%`** |
| Server Alloc Rate | `48.40 MB/s` | `39.43 MB/s` | **`37.43 MB/s`** | **`-5.1%`** |
| Server GC Count (120s) | `119.7` | `92.3` | **`78.0`** | **`-15.5%`** |
| Server GC Pause Total | `992 ms` | `806 ms` | **`730 ms`** | **`-9.4%`** |
| Server Peak Heap | `1804 MB` | `1297 MB` | **`969 MB`** | **`-25.3%`** |

- **JFR Verification (`tour` trial 1 `client.jfr`):** `jdk.GarbageCollection` events dropped from `263` (`stack_no_ijwfps`) to **`201`** (`stack_v3`, `-23.6%`).
- **JFR Verification (`mp_server` trial 1 `server.jfr`):** `jdk.GarbageCollection` events dropped from `83` (`stack_no_ijwfps`) to **`66`** (`stack_v3`, `-20.5%`).
