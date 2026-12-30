<p align="center">
  <img src="https://raw.githubusercontent.com/hihumanzone/ijwfps/main/assets/banner.gif" alt="IJWFPS Banner" width="760" />
</p>

# Welcome to the I Just Want FPS (IJWFPS) Wiki

**I Just Want FPS (`IJWFPS`)** is a zero-configuration Fabric performance optimization mod for **Minecraft: Java Edition**, engineered for **strict 1:1 vanilla parity**—accelerating client frame rate, frame pacing (`P99` and hitches on both high-end and low-end 4-core iGPU systems), entity rendering, chunk meshing, server AI ticks, lighting, world generation, singleplayer chunk transfer, and asset reloads on top of both vanilla and an already-optimized companion stack (`Sodium`, `Lithium`, `Iris`, `ModernFix`, `MoreCulling`, `ImmediatelyFast`, and others).

This wiki documents the entire `5.0.0` release from A to Z: every single one of the **80 registered features** across **188 mixins** (plus `1` Vulkan GLSL vertex shader), how vanilla behaves, why each hot path is slow, how IJWFPS improves it, how parity is proven, and every real measured benchmark.

---

## Where Should You Start?

| If you are a... | Start here |
|---|---|
| **Player** looking to install and get the best FPS | [Installation & Requirements](Installation-and-Requirements) → [Compatibility & Mod Stack](Compatibility-and-Recommended-Stack) |
| **Curious reader** wanting to know how IJWFPS works | [Architecture Overview](Architecture-Overview) → [Feature Index (All 80)](Feature-Index) |
| **Modpack creator** verifying benchmarks and conflicts | [Benchmarks & Methodology](Benchmarks-and-Methodology) → [Compatibility & Mod Stack](Compatibility-and-Recommended-Stack) |
| **Mod author** resolving a conflict or overriding a feature | [Mod Author Overrides API](Mod-Author-Overrides-API) → [Feature Index (All 80)](Feature-Index) |
| **Developer / Contributor** building, testing, or profiling | [Building & Contributing](Building-and-Contributing) → [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) |

---

## High-Level Optimization Map (`80` Features · `188` Mixins)

```mermaid
flowchart TD
    Registry["FeatureRegistry (80 features / 188 mixins)\nIjwfpsMixinPlugin + FeatureResolver DAG"]
    Registry --> Client["Client Rendering, Scheduling & UI\nD1 · D2 · D3 · D4 · D5 · D6 · D7"]
    Registry --> Common["Server, Worldgen, Lighting & I/O\nD2 · D5 · D6 · D9 · D10 · D11 · D12"]

    Client --> D2["D2: Client Loop & Thread Arbitration (1)"]
    Client --> D3["D3: RenderPearl Vulkan & GPU Backend (8)"]
    Client --> D4["D4: Core Rendering & Zero-Copy Staging (10)"]
    Client --> D5["D5: Terrain Meshing & Culling Seam (12)"]
    Client --> D6["D6: Entities, Instancing & Particles (16)"]
    Client --> D7["D7: UI, HUD, Text & Fonts (8)"]
    Client --> D1["D1: Boot & Asset Reloads (3)"]

    Common --> D910["D9–D10: Server Chunk Cache, AI & Lighting (10)"]
    Common --> D11["D11: Worldgen, Noise & Biomes (9)"]
    Common --> D12["D12: Networking, NBT & Disk I/O (3)"]
```

*(Domain `D8` Audio intentionally ships with `0` active mixins; see [Vanilla Parity & Safety](Vanilla-Parity-and-Safety) and [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations) for the measured evidence behind that decision.)*

---

## Browse All Optimization Domains

| Domain | Wiki Page | Features | Highlights (`+ IJWFPS 5.0.0` vs 17-Mod Stack) |
|---|---|---:|---|
| **D2** | [Client Loop & Scheduling](Opt-Client-Loop-and-Scheduling) | `1` | Core priority & Windows EcoQoS arbitration fixing 4-core worker starvation (`-28%` to `-61%` Tier-L `P99`, `-70%` to `-100%` hitches) |
| **D3** | [Vulkan & GPU Backend](Opt-RenderPearl-Vulkan-Backend) | `8` | Persistent VMA mapping, FBO cache, state dedup, Sync2 scoped barriers, primary-CB swapchain blit |
| **D4** | [Core Rendering & Staging](Opt-Core-Rendering-and-Staging) | `10` | Zero-copy `HOST_CACHED` staging writes with circuit breaker, bounded frame arena, weather column cache (`-45.6%` base draw frame time) |
| **D5** | [Terrain Meshing & Culling](Opt-Terrain-Meshing-and-Culling) | `12` | `BlockState` dispatch cache, word-loop sub-box unpacking, fixed `DirectionalVisGraph`, Sodium worker priority arbitration (`-29.3%` section meshing time) |
| **D6** | [Entities & Particles](Opt-Entities-and-Particles) | `16` | Hardware GPU `ModelPart` instancing (`V5-RFC-015`), C2-inlined cuboid/normal fast path, lazy `EntityRenderer` cache, FRAPI bypass, particle batching (`-58.5%` entity frame time, `-35.0%` particle frame time) |
| **D7** | [UI, HUD, Text & Fonts](Opt-UI-HUD-Text-and-Fonts) | `8` | Two-pass glowing text un-interleaving, retained sign text geometry, ASCII glyph cache, single-pass text/outline emission (`-75.3%` text/F3 frame time on RTX 5070; `-45.3%` / `-96%` hitches on 4-core iGPU) |
| **D9–D10** | [Server, World, AI & Lighting](Opt-Server-World-AI-and-Lighting) | `10` | `O(Δ)` Copy-on-Write paged light storage, `8×8` spatial chunk cache, `O(N)` item sensor, primitive entity sort, 32-bit pathfinder bitmask (`-12.9%` server AI MSPT) |
| **D11** | [Worldgen, Noise & Biomes](Opt-Worldgen-Noise-and-Biomes) | `9` | 12-cell aquifer column cache, pooled `DensityBuffer`s, SoA `Climate.RTree`, compiled `SurfaceRules` (`-12.6%` `ms/chunk`, bit-exact 3-dim `SHA-256`) |
| **D12** | [Serialization, NBT & I/O](Opt-Serialization-NBT-and-IO) | `3` | Zero-wire singleplayer chunk/light loopback, compact `32 B` `IjwfpsSmallTagMap` for Lithium, direct chunk section NBT serialization bypassing DFU |
| **D1** | [Boot & Asset Reloads](Opt-Boot-and-Asset-Reloads) | `3` | Parallel work-stealing `SpriteLoader` mipmaps + direct atlas upload, lazy `FontSet` width deferral under `ModernFix` (`-19.0%` Tier-L `F3 + T` reload time) |

---

## Core Design Principles

1. **Zero Configuration Required:** Drop the JAR into `mods/`. Companion-mod detection, backend capability probing (Vulkan vs. OpenGL fallback), conflict avoidance, verified version-range guards, and circuit-breaker fallbacks happen automatically at startup.
2. **Strict 1:1 Vanilla Parity:** IJWFPS never trades visuals, audio, redstone timing, mob AI tie-breaking, or worldgen seeds for speed. Every release passes a 7-layer differential parity suite (JUnit/`jqwik`/JOL/JCStress, Class-B draw-stream exact comparison, Class-C pixel/4-scene fog checks, LunarG Vulkan SyncVal, Audio Differential Oracle, dual-GC `ZGC`+`G1`, and genuine OpenGL fallback).
3. **Evidence First:** Every optimization in `5.0.0` earned its place with statistically validated millisecond-first measurements across high-end and low-end hardware plus a 24-run Plackett–Burman interaction screen; prototypes that showed noise, regressions, or parity risk were deleted and documented honestly in [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations).
