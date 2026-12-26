# Architecture Overview

IJWFPS `4.0.0` is structured as a **declarative, registry-driven, zero-configuration optimization engine**. Instead of scattering ad-hoc mod checks across dozens of mixins, every single optimization feature, its dependencies, its companion version bounds, and its exact mixin ownership live in one strongly validated catalog.

---

## Startup & Resolution Pipeline

When Fabric Loader loads [`src/main/resources/ijwfps.mixins.json`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/ijwfps.mixins.json), SpongePowered Mixin instantiates [`IjwfpsMixinPlugin`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/IjwfpsMixinPlugin.java) before any Minecraft target classes are transformed:

```mermaid
flowchart TD
    Boot["Fabric Loader loads ijwfps.mixins.json"] --> Plugin["IjwfpsMixinPlugin.onLoad()"]
    Plugin --> Env["ModEnvironment.fromFabricLoader()\n(loaded mod IDs + SemVer versions)"]
    Plugin --> Overrides["ExternalOverrideReader.fromFabricLoader()\n(custom.ijwfps:overrides from all mods)"]
    Plugin --> Reg["FeatureRegistry.all()\n(70 features · 155 mixins)"]

    Env --> Resolver["FeatureResolver.resolve()\n4-Stage Deterministic DAG"]
    Overrides --> Resolver
    Reg --> Resolver

    Resolver --> S1["Stage 1: Hard Mod Contracts\nrequiresMods · conflictsWith · supportedModRanges"]
    S1 --> S2["Stage 2: External Overrides\nfalse always beats conflicting true"]
    S2 --> S3["Stage 3: Harness Filter Hook\nconstant false in release JARs"]
    S3 --> S4["Stage 4: Transitive DAG Cascade\nfixed-point dependsOn propagation"]

    S4 --> Runtime["IjwfpsRuntime.setResolution()"]
    Runtime --> ShouldApply["shouldApplyMixin() -> O(1) lookup"]
    ShouldApply --> PostApply["postApply() -> AsmPostApplyHooks\n(3 isolated companion seams)"]
```

### Key Resolution Guarantees
1. **Hard Contracts Cannot Be Force-Enabled:** If a feature's `requiresMods` is missing, its `conflictsWith` mod is loaded, or a companion mod's version falls outside `supportedModRanges`, an external `true` override can never force-enable it.
2. **Fail-Safe Precedence:** If two mods declare conflicting external overrides (`true` vs. `false`), `false` always wins. Malformed metadata logs a `WARN` and never crashes startup.
3. **Transitive DAG Cascade:** Disabling any foundational feature (for example, `render.direct_buffer_access`) automatically disables every downstream feature that `dependsOn` it (such as `compat.sodium.entity_batch`, `compat.sodium.baked_model_encoder`, `compat.sodium.multi_quad_batch`, and `compat.sodium.baked_glyph_fast`) until a fixed point is reached. Cycle detection (`3`-color DFS) and 1:1 mixin ownership are enforced in [`FeatureResolver.validateCatalog`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureResolver.java).
4. **Zero Test Hooks in Release JARs:** [`FeatureFilterHook`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureFilterHook.java) compiles to a constant `return false;` in production JARs (zero `System.getProperty` reads). The separate `benchJar` Gradle task swaps in an ablation hook solely for automated ON/OFF testing, and [`RegistryAndHygieneTest`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java) inspects production `.class` bytecode with ASM to guarantee zero test hooks leak into release builds.

---

## Package Structure (`258` Main Java Files)

IJWFPS enforces a strict **3-layer separation** so optimization logic is pure Java that can be unit-tested, property-tested with `jqwik`, and microbenchmarked with JMH without booting Minecraft:

| Package | Files | Purpose |
|---|---:|---|
| [`com.ijwfps`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps) | `4` | Minimal Fabric entrypoints (`IjwfpsMod`, `IjwfpsClientMod`) and mod-presence flags (`IjwfpsConfig`). |
| [`com.ijwfps.registry`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/registry) | `10` | `FeatureRegistry`, `FeatureDef`, `Domain`, `RiskBand`, `ModEnvironment`, `ExternalOverrideReader`, `FeatureResolver`, `IjwfpsRuntime`, `FeatureFilterHook`, `IjwfpsMixinPlugin`. |
| [`com.ijwfps.core.*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/core) | `41` | Pure-Java data structures, math kernels, arenas, scratch pools, caches, and emitters (`assets`, `chunk`, `collections`, `io`, `math`, `render`, `server`, `vulkan`, `worldgen`). |
| [`com.ijwfps.bridge.*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/bridge) | `48` | Narrow duck-typing interfaces (`chunk`, `entity`, `render`, `server`, `vulkan`, `worldgen`) plus `bridge.asm.AsmPostApplyHooks`. |
| [`com.ijwfps.mixin.d*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/mixin) | `155` | Thin, domain- and feature-scoped Mixin classes (`60` common + `95` client) delegating heavy work to `core.*`. |

---

## The 12 Performance Domains

All Minecraft and RenderPearl subsystems were inventoried across **12 equal-priority domains** in [`Domain.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/Domain.java):

| Code | Domain | Active Features (`4.0.0`) | Mixins | Wiki Page |
|---|---|---:|---:|---|
| `d1` | Boot, Classloading, Registries & Assets | `2` | `6` | [Boot & Asset Reloads (D1)](Opt-Boot-and-Asset-Reloads) |
| `d2` | Client Main Loop, Scheduling & Input | `0` | `0` | *No safe net-positive headroom; see [Vanilla Parity & Safety](Vanilla-Parity-and-Safety)* |
| `d3` | RenderPearl / Low-Level GPU Backend | `8` | `15` | [Vulkan & GPU Backend (D3)](Opt-RenderPearl-Vulkan-Backend) |
| `d4` | Core Rendering Pipeline, FrameGraph & Staging | `10` | `21` | [Core Rendering & Staging (D4)](Opt-Core-Rendering-and-Staging) |
| `d5` | Terrain Meshing, Culling & Chunk Rendering | `11` | `21` | [Terrain Meshing & Culling (D5)](Opt-Terrain-Meshing-and-Culling) |
| `d6` | Entities, Block Entities & Particles | `13` | `26` | [Entities & Particles (D6)](Opt-Entities-and-Particles) |
| `d7` | UI, HUD, Text & Fonts | `6` | `17` | [UI, HUD, Text & Fonts (D7)](Opt-UI-HUD-Text-and-Fonts) |
| `d8` | Audio & Streaming | `0` | `0` | *Intentionally untouched for 100% vanilla audio; see [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations)* |
| `d9` | Server Tick Loop, Chunk Scheduling & Concurrency | `1` | `2` | [Server, World, AI & Lighting (D9–D10)](Opt-Server-World-AI-and-Lighting) |
| `d10` | World Mechanics, Physics, AI, Redstone & Lighting | `8` | `17` | [Server, World, AI & Lighting (D9–D10)](Opt-Server-World-AI-and-Lighting) |
| `d11` | Worldgen, Noise, Biomes, Features & Structures | `9` | `27` | [Worldgen, Noise & Biomes (D11)](Opt-Worldgen-Noise-and-Biomes) |
| `d12` | Networking, Serialization, NBT & Disk I/O | `2` | `3` | [Serialization, NBT & I/O (D12)](Opt-Serialization-NBT-and-IO) |
| **Total** | **10 Active / 12 Audited Domains** | **`70`** | **`155`** | **[Feature Index (All 70)](Feature-Index)** |

---

## Five-Band Risk Classification (`RiskBand`)

Every registered feature is tagged with a risk band in [`RiskBand.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/RiskBand.java) that scales the required proof and safety guards:

| Band | Scope | Count in `4.0.0` | Mandatory Proof & Guards |
|---|---|---:|---|
| **`R1`** | Minimal risk — local surgical cleanup or tiny cache | `13` | Unit parity test + benchmark confirmation |
| **`R2`** | Below-moderate risk — compact structures, localized caches, companion seams | `44` | Unit/property tests + reload/invalidation check + companion range guard |
| **`R3`** | Moderate risk — multi-class subsystem tuning, Vulkan state/barriers, compiled rules | `12` | Full 5-layer differential parity (FLIP/SyncVal/SHA-256) + stress checks |
| **`R4`** | Moderately risky structural change — cross-subsystem staging/layout | `1` (`render.staged_direct_write`) | Mandatory runtime circuit-breaker fallback + pool hysteresis + SyncVal |
| **`R5`** | High-ambition architectural redesign | `0` | Reserved for future architectures requiring full fail-safe fallback |

---

## Isolated ASM Post-Apply Hooks

Only **3** companion-mod seams cannot be expressed cleanly with standard Mixin annotations because they target another mod's injected synthetic methods, fields, or `invokedynamic` call sites. All 3 are isolated in [`AsmPostApplyHooks.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java), verify exact bytecode descriptors, and fall back gracefully with a `WARN` if an upstream mod changes shape:

1. **Lithium `CompoundTag` allocators** (`compat.lithium.compound_tag_small_map`) — redirects Lithium's `createEmptyObject2ObjectOpenHashMap` and `shallowCopyToObject2ObjectOpenHashMap` synthetic helpers to lazy `IjwfpsSmallTagMap`.
2. **Sodium `ModelCuboid` getter** (`compat.sodium.entity_batch`) — binds `ijwfps$getSodiumCuboid()` directly to Sodium's injected `ModelCuboid` field on `ModelPart.Cube`.
3. **Sodium `BlockRenderer.renderModel` lambdas** (`compat.sodium.block_renderer_lambdas`) — replaces two per-block capturing `invokedynamic` lambdas (`Predicate.test`, `Bufferer.emit`) with cached `GETFIELD` loads.
