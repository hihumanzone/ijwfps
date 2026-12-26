<p align="center">
  <img src="https://raw.githubusercontent.com/hihumanzone/ijwfps/main/assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

# Welcome to the I Just Want FPS (IJWFPS) Wiki

**I Just Want FPS (`IJWFPS`)** is a zero-configuration Fabric performance optimization mod for **Minecraft: Java Edition**, engineered for **strict 1:1 vanilla parity**—accelerating client frame rate, frame pacing (`1%` and `0.1%` lows), chunk meshing, server AI ticks, lighting, world generation, serialization, and asset reloads on top of both vanilla and an already-optimized companion stack (`Sodium`, `Lithium`, `ModernFix`, `MoreCulling`, `ImmediatelyFast`, and others).

This wiki documents the entire `4.0.0` release from A to Z: every single one of the **70 registered features** across **155 mixins**, how vanilla behaves, why each hot path is slow, how IJWFPS improves it, how parity is proven, and every real measured benchmark.

---

## Where Should You Start?

| If you are a... | Start here |
|---|---|
| **Player** looking to install and get the best FPS | [Installation & Requirements](Installation-and-Requirements) → [Compatibility & Mod Stack](Compatibility-and-Recommended-Stack) |
| **Curious reader** wanting to know how IJWFPS works | [Architecture Overview](Architecture-Overview) → [Feature Index (All 70)](Feature-Index) |
| **Modpack creator** verifying benchmarks and conflicts | [Benchmarks & Methodology](Benchmarks-and-Methodology) → [Compatibility & Mod Stack](Compatibility-and-Recommended-Stack) |
| **Mod author** resolving a conflict or overriding a feature | [Mod Author Overrides API](Mod-Author-Overrides-API) → [Feature Index (All 70)](Feature-Index) |
| **Developer / Contributor** building, testing, or profiling | [Building & Contributing](Building-and-Contributing) → [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) |

---

## High-Level Optimization Map (`70` Features · `155` Mixins)

```mermaid
flowchart TD
    Registry["FeatureRegistry (70 features / 155 mixins)\nIjwfpsMixinPlugin + FeatureResolver DAG"]
    Registry --> Client["Client Rendering & UI\nD1 · D3 · D4 · D5 · D6 · D7"]
    Registry --> Common["Server, Worldgen & I/O\nD5 · D9 · D10 · D11 · D12"]

    Client --> D3["D3: RenderPearl Vulkan & GPU Backend (8)"]
    Client --> D4["D4: Core Rendering & Zero-Copy Staging (10)"]
    Client --> D5["D5: Terrain Meshing & Culling Seam (11)"]
    Client --> D6["D6: Entities & Particles (13)"]
    Client --> D7["D7: UI, HUD, Text & Fonts (6)"]
    Client --> D1["D1: Boot & Asset Reloads (2)"]

    Common --> D910["D9–D10: Server Chunk Cache, AI & Lighting (9)"]
    Common --> D11["D11: Worldgen, Noise & Biomes (9)"]
    Common --> D12["D12: Serialization, NBT & I/O (2)"]
```

*(Domains `D2` Client Main Loop and `D8` Audio intentionally ship with `0` active mixins; see [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) and [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations) for the measured evidence behind that decision.)*

---

## Browse All Optimization Domains

| Domain | Wiki Page | Features | Highlights (`+ IJWFPS 4.0.0` vs 16-Mod Stack) |
|---|---|---:|---|
| **D3** | [Vulkan & GPU Backend](Opt-RenderPearl-Vulkan-Backend) | `8` | Persistent VMA mapping, FBO cache, state dedup, Sync2 scoped barriers, primary-CB swapchain blit |
| **D4** | [Core Rendering & Staging](Opt-Core-Rendering-and-Staging) | `10` | Zero-copy `HOST_CACHED` staging writes with circuit breaker, bounded frame arena, weather column cache (`+46.1%` base draw FPS) |
| **D5** | [Terrain Meshing & Culling](Opt-Terrain-Meshing-and-Culling) | `11` | `BlockState` dispatch cache, word-loop sub-box unpacking, fixed `DirectionalVisGraph` (`-29.3%` section meshing time) |
| **D6** | [Entities & Particles](Opt-Entities-and-Particles) | `13` | Lazy `EntityRenderer` cache, ZYX `VarHandle` rotation, pure-vanilla FRAPI bypass, multi-quad & particle batching (`+60.4%` entity FPS, `+52.8%` particle FPS) |
| **D7** | [UI, HUD, Text & Fonts](Opt-UI-HUD-Text-and-Fonts) | `6` | ASCII glyph cache, 2D glyph scratch, single-pass text/outline emission, pooled GUI item states (`+131.3%` text/F3 FPS, `+47.8%` GUI FPS) |
| **D9–D10** | [Server, World, AI & Lighting](Opt-Server-World-AI-and-Lighting) | `9` | 8×8 spatial chunk cache, `O(N)` item sensor, Schwartzian living sensor, 32-bit pathfinder bitmask, interior light hoisting (`-18.4%` server AI MSPT, `-4.7%` light updates) |
| **D11** | [Worldgen, Noise & Biomes](Opt-Worldgen-Noise-and-Biomes) | `9` | 12-cell aquifer column cache, pooled `DensityBuffer`s, SoA `Climate.RTree`, compiled `SurfaceRules` (`-12.5%` `ms/chunk`, bit-exact 3-dim `SHA-256`) |
| **D12** | [Serialization, NBT & I/O](Opt-Serialization-NBT-and-IO) | `2` | Compact `32 B` `IjwfpsSmallTagMap` for Lithium, direct chunk section NBT serialization bypassing DFU |
| **D1** | [Boot & Asset Reloads](Opt-Boot-and-Asset-Reloads) | `2` | True lazy `FontSet` width table deferral under `ModernFix`, fast mipmap coverage, `solidify`, and `copyRect` (`-20.7%` reload allocations, `-23.3%` worker CPU) |

---

## Core Design Principles

1. **Zero Configuration Required:** Drop the JAR into `mods/`. Companion-mod detection, conflict avoidance, verified version-range guards, and fallback selection happen automatically at startup.
2. **Strict 1:1 Vanilla Parity:** IJWFPS never trades visuals, audio, redstone timing, mob AI tie-breaking, or worldgen seeds for speed. Every release passes a 5-layer differential parity suite (JUnit/`jqwik`, 3-dimension `SHA-256`, NVIDIA FLIP 1.7 Golden Frames, LunarG Vulkan SyncVal, and the Audio Differential Oracle).
3. **Evidence First:** Every optimization in `4.0.0` earned its place with statistically validated measurements; prototypes that showed noise, regressions, or parity risk were retired and documented honestly in [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations).
