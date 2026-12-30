# Compatibility & Recommended Mod Stack

IJWFPS is built to work **alongside** the modern Fabric performance ecosystem rather than duplicating or fighting it. Every companion hook is guarded by declarative mod-presence rules, conflict rules, and SemVer version-range bounds in [`FeatureRegistry.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureRegistry.java).

---

## Recommended Companion Stack (`17` Companion Mods + `IJWFPS`)

This is the exact `18`-mod stack validated and benchmarked for `IJWFPS 5.0.0`:

| Mod | Role in Stack | Tested Version |
|---|---|---|
| **Fabric API** | Core Fabric API & Renderer API (`fabric-renderer-api-v1`) | `0.170.1` |
| **Sodium** | Modern terrain & chunk rendering engine | `0.9.4` |
| **Iris** | Modern Vulkan/OpenGL shader pipeline (`shaders OFF` & `shaders ON`) | `1.12.5` |
| **Lithium** | General server/world physics, AI, and chunk optimizations | `0.27.1` |
| **ModernFix** | Memory savings, lazy resource/glyph loading, fast startup | `5.29.1-build.2` |
| **FerriteCore** | Block-state & model memory footprint reduction | `9.0.0` |
| **ImmediatelyFast** | Batched HUD, text, map, and immediate-mode rendering | `1.18.1` |
| **Entity Culling** | Async ray-traced occlusion culling for hidden entities/block entities | `1.12.3` |
| **MoreCulling** | Expanded block/entity face culling | `1.10.0-beta.1` |
| **Better Block Entities** | Faster rendering for block entities (chests, signs, banners, etc.) | `1.5.1` |
| **BadOptimizations** | Targeted client micro-optimizations (sky, lightmap, telemetry, etc.) | `3.0.2` |
| **Cull Leaves** *(optional)* | Thins interior leaf faces — *omit if you want strict vanilla foliage* | `4.1.2` |
| **Dynamic FPS** | Reduces background FPS/resource usage when the window is unfocused | `3.11.11` |
| **Sodium Extra** | Additional video/particle/animation controls for Sodium | `0.9.10` |
| **Reese's Sodium Options** | Improved video settings UI for Sodium | `2.2.9` |
| **Cloth Config** | Configuration library used by companion mods | `26.4.173` |
| **Fast IP Ping** | Prevents multiplayer server-list reverse-DNS lookup stalls | `1.0.13` |
| **I Just Want FPS (`IJWFPS`)** | Hardware entity instancing, Vulkan submission, zero-copy staging, core arbitration, retained sign text, Sodium/FRAPI/Lithium seams, AI, CoW lighting, worldgen, loopback, reloads | `5.0.0` |

> **Why isn't a config file needed?** When you drop IJWFPS into this stack, [`IjwfpsMixinPlugin`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/IjwfpsMixinPlugin.java) activates `74/80` features and automatically disables the `6` vanilla-only features that overlap with `Sodium`, `Iris`, or `Lithium`.

---

## Backend, Runtime & Additional Mod Compatibility

- **Vulkan 1.2+, DXGI Present & OIT (`improvedTransparency`):** Full acceleration including `render.staged_direct_write` and `render.entity_gpu_part_instancing` (verified with both `preferDXGIPresent:true` and `improvedTransparency:true`).
- **OpenGL Fallback (`GlBackend`):** Fully supported and verified on genuine `preferredGraphicsBackend:"opengl"` — Vulkan-specific features (`render.staged_direct_write`, `render.entity_gpu_part_instancing`) automatically yield to CPU paths with zero errors and `2/2` live reloads passing.
- **Dual-GC (`ZGC` & `G1GC`):** Verified on both Mojang's official `26.4.1` `ZGC` + Compact Object Headers runtime and legacy third-party-launcher `G1GC`.
- **Iris Shaders** *(both shaders OFF and shaders ON)*: IJWFPS detects `iris` automatically, disables conflicting vanilla `BufferBuilder` / `ModelPart` hooks (`render.vanilla_buffer_builder`, `entity.vanilla_model_part_compile`), and automatically yields `render.entity_gpu_part_instancing` whenever an Iris shaderpack is active.
- **ScalableLux**: Compatible; lighting mixins preserve standard `LayerLightEngine` contracts.
- **C2ME** & **VMP**: Compatible; worldgen scratch buffers use bounded worker-thread pools rather than shared mutable globals.

---

## Declared Incompatible Mods (`breaks`)

Declared directly in [`src/main/resources/fabric.mod.json`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/fabric.mod.json):

| Mod ID | Constraint | Why It Is Incompatible |
|---|---|---|
| `moonrise` (**Moonrise**) | `"*"` | Replaces core chunk storage, lighting, and tick scheduling internals that conflict structurally with IJWFPS's server/lighting/palette mixins and companion `Lithium` hooks. |
| `particle_core` (**Particle Core**) | `"*"` | Replaces and alters particle queueing/culling pipelines in ways that conflict with IJWFPS's particle batching and strict 1:1 vanilla particle parity guarantees. |

---

## Automatic Vanilla Fallback vs. Companion Seam Behavior

IJWFPS adapts automatically depending on which companion mods are installed:

### Auto-Disabled When Companion Mods Are Present (`conflictsWith`)

| Feature ID | Conflicts With | Reason |
|---|---|---|
| `vulkan.vanilla_chunk_gpu_data` | `sodium` | Sodium replaces vanilla chunk section GPU buffer uploads. |
| `render.vanilla_chunk_draw` | `sodium` | Sodium replaces vanilla `LevelRenderer` chunk draw assembly. |
| `render.vanilla_vertex_math` | `sodium` | Sodium provides its own optimized `VertexConsumer` matrix math. |
| `render.vanilla_buffer_builder` | `sodium`, `iris` | Sodium/Iris instrument `BufferBuilder` vertex formatting. |
| `entity.vanilla_model_part_compile` | `sodium`, `iris` | Sodium replaces `ModelPart.Cube.compile` (covered by `compat.sodium.entity_batch` instead). |
| `world.simple_bit_storage` | `lithium` | Lithium already replaces `SimpleBitStorage` validation paths. |

### Verified Companion Version-Range Guards (`supportedModRanges`)

To prevent crashes when a companion mod releases a breaking internal refactor, every companion-targeting `compat.*` feature in [`FeatureRegistry.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureRegistry.java) declares a verified SemVer range. If an installed version falls outside its verified range, **only that companion seam auto-disables** (with a clear `WARN` log) while the rest of IJWFPS keeps working:

| Constant in `FeatureRegistry` | Mod ID | Verified Range | Protected Features |
|---|---|---|---|
| `SODIUM_VERIFIED_RANGE` | `sodium` | `>=0.9.0 <0.10.0` | `12` `compat.sodium.*` & `compat.moreculling.fast_shape_cache` |
| `MORECULLING_VERIFIED_RANGE` | `moreculling` | `>=1.10.0-alpha.1 <2.0.0` | `compat.moreculling.fast_shape_cache`, `compat.moreculling.dispatch_cache` |
| `LITHIUM_VERIFIED_RANGE` | `lithium` | `>=0.27.0 <0.28.0` | `compat.lithium.palette_array_access`, `compat.lithium.compound_tag_small_map` |
| `MODERNFIX_VERIFIED_RANGE` | `modernfix` | `>=5.27.0 <6.0.0` | Reserved verified constant for ModernFix interop |
| `FRAPI_VERIFIED_RANGE` | `fabric-renderer-api-v1` | `>=18.0.0 <19.0.0` | `compat.fabric.block_model_fast_path` |

---

## Need to Disable a Specific Optimization From Another Mod?

Mod authors can disable any individual feature, prefix group, or entire domain cleanly via `custom."ijwfps:overrides"` in their `fabric.mod.json`—see [Mod Author Overrides API](Mod-Author-Overrides-API).
