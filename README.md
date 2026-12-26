<p align="center">
  <img src="assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

<h1 align="center">I Just Want FPS (IJWFPS)</h1>

<p align="center">
  Zero-configuration Fabric performance optimization mod for <strong>Minecraft: Java Edition</strong>,<br />
  built for <strong>strict 1:1 vanilla parity</strong> — engineered to push performance far beyond an already-optimized mod stack.
</p>

**I Just Want FPS (`IJWFPS`)** boosts FPS, smooths frame pacing (`1%` and `0.1%` lows), reduces GC stalls, and accelerates chunk meshing, server AI ticks, lighting, world generation, and asset reloads without changing visuals, sounds, redstone, or game mechanics. Drop it into your `mods` folder alongside `Sodium`, `Lithium`, and friends—no configuration required.

> **Note on AI use:** Almost all of the code in this project was written with AI. Humans defined the goals and design, reviewed the code between sessions, and studied the project thoroughly. Every change and addition was benchmarked and tested to confirm that it improves performance without side effects, including parity checks against vanilla. This is not blind AI output — the mod was built with real effort and care, using AI as a tool to make something good.

To see how **IJWFPS** improves performance—including technical deep-dives on all 70 optimizations, compatibility, full benchmarks, building from source, and licensing—visit the **[IJWFPS Wiki](https://github.com/hihumanzone/ijwfps/wiki)**.

---

<p align="center">
  <img src="assets/performance_comparison.gif" alt="Side-by-side Minecraft gameplay comparison: Without IJWFPS (16 Companion Mods) vs With IJWFPS (+ I Just Want FPS 4.0.0)" width="100%" />
</p>

### Test Stack Compared

| Without IJWFPS (`16` Mods) | With IJWFPS (`17` Mods) |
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
| — | **`I Just Want FPS (IJWFPS) 4.0.0`** *(added)* |
| `ImmediatelyFast 1.18.1` | `ImmediatelyFast 1.18.1` |
| `Lithium 0.27.1` | `Lithium 0.27.1` |
| `ModernFix 5.27.21-build.3` | `ModernFix 5.27.21-build.3` |
| `MoreCulling 1.10.0-beta.1` | `MoreCulling 1.10.0-beta.1` |
| `Reese's Sodium Options 2.2.9` | `Reese's Sodium Options 2.2.9` |
| `Sodium Extra 0.9.10` | `Sodium Extra 0.9.10` |
| `Sodium 0.9.4` | `Sodium 0.9.4` |

### Benchmarks (`IJWFPS 4.0.0`)

Measured across `5` interleaved cold-start trials on the `16`-mod test stack above with default settings. Full methodology, vanilla baselines, `1%` lows, allocation/GC data, and hardware specs are on the **[Benchmarks & Methodology](https://github.com/hihumanzone/ijwfps/wiki/Benchmarks-and-Methodology)** wiki page.

| Workload | Without IJWFPS | With IJWFPS | Improvement |
|---|---:|---:|---:|
| **Dense Text & F3 HUD** | `182.5 FPS` | **`422.3 FPS`** | **`+131.3%`** |
| **Dense Entities** | `321.6 FPS` | **`515.8 FPS`** | **`+60.4%`** |
| **Active Particles** | `1,235.8 FPS` | **`1,888.9 FPS`** | **`+52.8%`** |
| **Dense GUI & Tooltips** | `638.9 FPS` | **`944.5 FPS`** | **`+47.8%`** |
| **Dense Base Draw** | `746.8 FPS` | **`1,091.3 FPS`** | **`+46.1%`** |
| **Chunk Meshing** *(per section)* | `1,577.7 µs` | **`1,115.3 µs`** | **`-29.3%`** |
| **Server Entity AI** *(MSPT)* | `16.91 ms` | **`13.80 ms`** | **`-18.4%`** |
| **World Generation** *(per chunk)* | `15.83 ms` | **`13.85 ms`** | **`-12.5%`** |

---

<p align="center">
  <img src="assets/logo.png" alt="IJWFPS Icon" width="128" height="128" />
</p>
