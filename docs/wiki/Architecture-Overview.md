# Architecture Overview

IJWFPS `5.0.0` is structured as a **declarative, registry-driven, zero-configuration optimization engine**. Instead of scattering ad-hoc mod checks across dozens of mixins, every single optimization feature, its dependencies, its companion version bounds, and its exact mixin ownership live in one strongly validated catalog.

---

## Startup & Resolution Pipeline

When Fabric Loader loads [`src/main/resources/ijwfps.mixins.json`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/ijwfps.mixins.json), SpongePowered Mixin instantiates [`IjwfpsMixinPlugin`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/IjwfpsMixinPlugin.java) before any Minecraft target classes are transformed:

```mermaid
flowchart TD
    Boot["Fabric Loader loads ijwfps.mixins.json"] --> Plugin["IjwfpsMixinPlugin.onLoad()"]
    Plugin --> Env["ModEnvironment.fromFabricLoader()\n(loaded mod IDs + SemVer versions)"]
    Plugin --> Overrides["ExternalOverrideReader.fromFabricLoader()\n(custom.ijwfps:overrides from all mods)"]
    Plugin --> Reg["FeatureRegistry.all()\n(80 features · 188 mixins)"]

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

## Package Structure (`318` Main Java Files + `1` Vulkan GLSL Shader)

IJWFPS enforces a strict **layered separation** so optimization logic is pure Java that can be unit-tested, property-tested with `jqwik`, concurrency-tested with JCStress, and microbenchmarked with JMH without booting Minecraft:

| Package | Files | Purpose |
|---|---:|---|
| [`com.ijwfps`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps) | `3` | Minimal Fabric entrypoints (`IjwfpsMod`, `IjwfpsClientMod`) and mod-presence flags (`IjwfpsConfig`). |
| [`com.ijwfps.registry`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/registry) | `10` | `FeatureRegistry`, `FeatureDef`, `Domain`, `RiskBand`, `ModEnvironment`, `ExternalOverrideReader`, `FeatureResolver`, `IjwfpsRuntime`, `FeatureFilterHook`, `IjwfpsMixinPlugin`. |
| [`com.ijwfps.core.*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/core) | `46` | Pure-Java data structures, math kernels, arenas, scratch pools, caches, emitters, and V5 safety primitives (`core.v5` `OnDiskCrashSentinel`, `SwitchPoint` kill switches, Windows QoS). |
| [`com.ijwfps.engine.*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/engine) | `9` | V5 engine-level subsystems: hardware entity instancing (`StaticPartMeshAtlas`, `InstancedEntityPipelines`, `EntityGpuInstancer`), `O(Δ)` paged light storage, retained sign geometry, parallel atlas uploader, and singleplayer chunk loopback. |
| [`com.ijwfps.bridge.*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/bridge) | `62` | Narrow duck-typing interfaces (`chunk`, `entity`, `render`, `server`, `vulkan`, `worldgen`, `v5`) plus `bridge.asm.AsmPostApplyHooks`. |
| [`com.ijwfps.mixin.d*`](https://github.com/hihumanzone/ijwfps/tree/main/src/main/java/com/ijwfps/mixin) | `188` | Thin, domain- and feature-scoped Mixin classes (`70` common + `118` client) delegating heavy work to `core.*` and `engine.*`. |

---

## The 12 Performance Domains

All Minecraft and RenderPearl subsystems were inventoried across **12 equal-priority domains** in [`Domain.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/Domain.java):

| Code | Domain | Active Features (`5.0.0`) | Mixins | Wiki Page |
|---|---|---:|---:|---|
| `d1` | Boot, Classloading, Registries & Assets | `3` | `8` | [Boot & Asset Reloads (D1)](Opt-Boot-and-Asset-Reloads) |
| `d2` | Client Main Loop, Scheduling & Input | `1` | `3` | [Client Loop & Scheduling (D2)](Opt-Client-Loop-and-Scheduling) |
| `d3` | RenderPearl / Low-Level GPU Backend | `8` | `15` | [Vulkan & GPU Backend (D3)](Opt-RenderPearl-Vulkan-Backend) |
| `d4` | Core Rendering Pipeline, FrameGraph & Staging | `10` | `21` | [Core Rendering & Staging (D4)](Opt-Core-Rendering-and-Staging) |
| `d5` | Terrain Meshing, Culling & Chunk Rendering | `12` | `24` | [Terrain Meshing & Culling (D5)](Opt-Terrain-Meshing-and-Culling) |
| `d6` | Entities, Block Entities & Particles | `16` | `36` | [Entities & Particles (D6)](Opt-Entities-and-Particles) |
| `d7` | UI, HUD, Text & Fonts | `8` | `23` | [UI, HUD, Text & Fonts (D7)](Opt-UI-HUD-Text-and-Fonts) |
| `d8` | Audio & Streaming | `0` | `0` | *Intentionally untouched for 100% vanilla audio; see [Rejected & Retired Ideas](Rejected-and-Retired-Optimizations)* |
| `d9` | Server Tick Loop, Chunk Scheduling & Concurrency | `1` | `2` | [Server, World, AI & Lighting (D9–D10)](Opt-Server-World-AI-and-Lighting) |
| `d10` | World Mechanics, Physics, AI, Redstone & Lighting | `9` | `20` | [Server, World, AI & Lighting (D9–D10)](Opt-Server-World-AI-and-Lighting) |
| `d11` | Worldgen, Noise, Biomes, Features & Structures | `9` | `27` | [Worldgen, Noise & Biomes (D11)](Opt-Worldgen-Noise-and-Biomes) |
| `d12` | Networking, Serialization, NBT & Disk I/O | `3` | `9` | [Serialization, NBT & I/O (D12)](Opt-Serialization-NBT-and-IO) |
| **Total** | **11 Active / 12 Audited Domains** | **`80`** | **`188`** | **[Feature Index (All 80)](Feature-Index)** |

---

## Five-Band Risk Classification (`RiskBand`)

Every registered feature is tagged with a risk band in [`RiskBand.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/RiskBand.java) that scales the required proof and safety guards:

| Band | Scope | Count in `5.0.0` | Mandatory Proof & Guards |
|---|---|---:|---|
| **`R1`** | Minimal risk — local surgical cleanup, priority tuning, or tiny cache | `16` | Unit parity test + benchmark confirmation |
| **`R2`** | Below-moderate risk — compact structures, localized caches, companion seams | `46` | Unit/property tests + reload/invalidation check + companion range guard |
| **`R3`** | Moderate risk — multi-class subsystem tuning, Vulkan state/barriers, CoW paging, loopback, parallel atlas | `15` | Full 7-layer differential parity (Class-B/Class-C/SyncVal/SHA-256/JCStress) + stress checks |
| **`R4`** | Moderately risky structural change — zero-copy staging, retained sign geometry | `2` (`render.staged_direct_write`, `render.retained_sign_text_geometry`) | Mandatory runtime circuit-breaker / strict epoch invalidation + SyncVal |
| **`R5`** | High-ambition architectural redesign — hardware GPU entity part instancing | `1` (`render.entity_gpu_part_instancing`) | `OnDiskCrashSentinel` + `SwitchPoint` kill switch + backend/shader/Iris automatic fallback + visual side-by-side approval |

---

## Isolated ASM Post-Apply Hooks

Only **3** companion-mod seams cannot be expressed cleanly with standard Mixin annotations because they target another mod's injected synthetic methods, fields, or `invokedynamic` call sites. All 3 are isolated in [`AsmPostApplyHooks.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/asm/AsmPostApplyHooks.java), verify exact bytecode descriptors, and fall back gracefully with a `WARN` if an upstream mod changes shape:

1. **Lithium `CompoundTag` allocators** (`compat.lithium.compound_tag_small_map`) — redirects Lithium's `createEmptyObject2ObjectOpenHashMap` and `shallowCopyToObject2ObjectOpenHashMap` synthetic helpers to lazy `IjwfpsSmallTagMap`.
2. **Sodium `ModelCuboid` getter** (`compat.sodium.entity_batch`) — binds `ijwfps$getSodiumCuboid()` directly to Sodium's injected `ModelCuboid` field on `ModelPart.Cube`.
3. **Sodium `BlockRenderer.renderModel` lambdas** (`compat.sodium.block_renderer_lambdas`) — replaces two per-block capturing `invokedynamic` lambdas (`Predicate.test`, `Bufferer.emit`) with cached `GETFIELD` loads.
