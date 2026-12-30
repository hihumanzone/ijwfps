<p align="center">
  <img src="assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong>,<br />
  built for <strong>strict 1:1 vanilla parity</strong> — engineered to push performance far beyond an already-optimized mod stack.
</p>

**I Just Want FPS (`IJWFPS`)** boosts FPS, smooths frame pacing (`1%` lows and hitches on both high-end and low-end hardware), reduces GC stalls, and accelerates entity rendering, UI/text, chunk meshing, server AI ticks, lighting, world generation, singleplayer chunk transfer, and asset reloads without changing visuals, sounds, redstone, or game mechanics. Drop it into your `mods` folder alongside `Sodium`, `Lithium`, and friends—no configuration required.

> **Note on AI use:** Almost all of the code in this project was written with AI. Humans defined the goals and design, reviewed the code between sessions, and studied the project thoroughly. Every change and addition was benchmarked and tested to confirm that it improves performance without side effects, including parity checks against vanilla. This is not blind AI output — the mod was built with real effort and care, using AI as a tool to make something good.

To see how **IJWFPS** improves performance—including technical deep-dives on all 79 optimizations, compatibility, full multi-tier benchmarks, building from source, and licensing—visit the **[IJWFPS Wiki](https://github.com/hihumanzone/ijwfps/wiki)**.

---

<p align="center">
  <img src="assets/performance_comparison.gif" alt="Side-by-side Minecraft gameplay comparison: Without IJWFPS vs With IJWFPS" width="100%" />
</p>

### Test Stack Compared

| Without IJWFPS (`17` Mods) | With IJWFPS (`18` Mods) |
|---|---|
| `BadOptimizations 3.0.2` | `BadOptimizations 3.0.2` |
| `Better Block Entities 1.5.1` | `Better Block Entities 1.5.1` |
| `Cloth Config 26.4.173` | `Cloth Config 26.4.173` |
| `Cull Leaves 4.1.2` | `Cull Leaves 4.1.2` |
| `Dynamic FPS 3.11.11` | `Dynamic FPS 3.11.11` |
| `Entity Culling 1.12.3` | `Entity Culling 1.12.3` |
| `Fabric API 0.170.1` | `Fabric API 0.170.1` |
| `Fast IP Ping 1.0.13` | `Fast IP Ping 1.0.13` |
| `FerriteCore 9.0.0` | `FerriteCore 9.0.0` |
| — | **`I Just Want FPS (IJWFPS) 5.0.1`** *(added)* |
| `ImmediatelyFast 1.18.1` | `ImmediatelyFast 1.18.1` |
| `Iris 1.12.5` | `Iris 1.12.5` |
| `Lithium 0.27.1` | `Lithium 0.27.1` |
| `ModernFix 5.29.1-build.2` | `ModernFix 5.29.1-build.2` |
| `MoreCulling 1.10.0-beta.1` | `MoreCulling 1.10.0-beta.1` |
| `Reese's Sodium Options 2.2.9` | `Reese's Sodium Options 2.2.9` |
| `Sodium Extra 0.9.10` | `Sodium Extra 0.9.10` |
| `Sodium 0.9.4` | `Sodium 0.9.4` |

### Benchmarks (`IJWFPS 5.0.1`)

Measured across randomized paired cold-start trials on the `17`-mod test stack above using Minecraft `26.4.1`'s official `ZGC` runtime and default settings. Full millisecond tables, `4.0.0 → 5.0.1` comparisons, low-end `4`-core iGPU (`ZGC` & `G1`) data, vanilla baselines, and 2-hour endurance soak results are on the **[Benchmarks & Methodology](https://github.com/hihumanzone/ijwfps/wiki/Benchmarks-and-Methodology)** wiki page.

| Workload | Without IJWFPS | With IJWFPS `5.0.1` | Improvement |
|---|---:|---:|---:|
| **Dense Text & F3 HUD** *(RTX 5070)* | `154.8 FPS` (`6.46 ms`) | **`626.8 FPS`** (`1.60 ms`) | **`-75.3%` frame time (`4.0×` FPS)** |
| **Dense Entities** *(RTX 5070)* | `308.1 FPS` (`3.25 ms`) | **`570.0 FPS`** (`1.75 ms`) | **`-46.0%` frame time (`1.85×` FPS)** |
| **Dense Base Draw** *(RTX 5070)* | `703.1 FPS` (`1.42 ms`) | **`1,043.6 FPS`** (`0.96 ms`) | **`-32.6%` frame time (`1.48×` FPS)** |
| **Active Particles** *(RTX 5070)* | `1,064.2 FPS` (`0.94 ms`) | **`1,637.2 FPS`** (`0.61 ms`) | **`-35.0%` frame time (`1.54×` FPS)** |
| **Low-End Text & F3** *(4 E-cores, iGPU, 2 GB)* | `103.8 FPS` (`P99 25.2 ms`) | **`189.6 FPS`** (`P99 9.9 ms`) | **`-45.3%` frame time · `-96%` hitches** |
| **Low-End Entities** *(4 E-cores, iGPU, 2 GB)* | `127.3 FPS` (`P99 15.8 ms`) | **`140.5 FPS`** (`P99 13.1 ms`) | **`-9.4%` frame time · `-67%` hitches** |
| **Resource Reload (`F3 + T`)** *(4 E-cores)* | `1,235.0 ms` | **`999.8 ms`** | **`-19.0%` reload time** |
| **Server Entity AI** *(MSPT)* | `20.22 ms` | **`17.62 ms`** | **`-12.9%` MSPT** |
| **World Generation** *(per chunk)* | `16.00 ms` | **`13.99 ms`** | **`-12.6%` `ms/chunk`** |

---

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>
