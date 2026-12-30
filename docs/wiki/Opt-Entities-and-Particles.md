# Entities & Particles (Domain D6)

Domain **D6** is IJWFPS's largest domain (**`13` features**), targeting dense mob/villager rendering, item frames and block displays, entity model transforms, particle physics, and billboard particle vertex emission.

In final V4 release benchmarks (`STACK_NO_IJW → STACK_V4`), Domain D6 (paired with D3/D4) drives **`W2_entities`** from **`321.6 → 515.8 FPS` (`+60.4%` vs Stack, `+141.5%` vs Vanilla, `1%` low `+48.5%`)** and **`W3_particles_active`** from **`1,235.8 → 1,888.9 FPS` (`+52.8%` vs Stack, `-67.9%` render allocations)**.

## Features on This Page (`13` Features · `27` Mixins: `3` Common + `24` Client)

| Feature ID | Risk | Era / RFC | Active on 17-Mod Stack | Summary |
|---|---|---|---|---|
| [`particle.light_cache`](#particlelight_cache) | `R2` | V3 Foundation | Active | Caches per-particle light coords keyed by `(bx, by, bz, ClientLevelLightEpoch)` |
| [`particle.single_quad_fast`](#particlesingle_quad_fast) | `R1` | V3 Foundation | Active | Reuses Render-thread scratch `Quaternionf` in `SingleQuadParticle.extract` |
| [`entity.vanilla_model_part_compile`](#entityvanilla_model_part_compile) | `R2` | V3 Foundation | Auto-disabled (`conflictsWith: sodium, iris`) | Zero-alloc scalar transforms + batch 36-byte `ENTITY` vertex writes for vanilla `ModelPart$Cube` |
| [`compat.sodium.entity_batch`](#compatsodiumentity_batch) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Reserves whole `ModelPart` directly into `BufferBuilder` via ASM `ModelCuboid` getter (zero `CallbackInfo`) |
| [`compat.sodium.baked_model_encoder`](#compatsodiumbaked_model_encoder) | `R2` | V3 Foundation | Active (`sodium 0.9.x`) | Unrolled 4-vertex direct `BufferBuilder` emission for Sodium `BakedModelEncoder.writeQuadVertices` |
| [`compat.sodium.quad_particle_batch`](#compatsodiumquad_particle_batch) | `R2` | **`RFC-006`** (M1) | Active *(works on BOTH Sodium & Vanilla!)* | Whole-layer direct `PARTICLE` vertex emission + rotated basis-vector cache (`1.64×` JMH) |
| [`particle.air_collision_fast_path`](#particleair_collision_fast_path) | `R2` | **`RFC-008`** (M1) | Active | Primitive swept-section open-air fast path + lazy `AABB` for `Particle.move` (`-58.1%` W3 allocs) |
| [`compat.sodium.vertex_serializer_cache`](#compatsodiumvertex_serializer_cache) | `R1` | V3 Foundation | Active (`sodium 0.9.x`) | Lock-free 16-slot direct-mapped identity cache ahead of `StampedLock` in `VertexSerializerRegistryImpl` |
| [`entity.renderer_lazy_cache`](#entityrenderer_lazy_cache) | `R1` | **`RFC-009`** (M2) | Active | Reload-safe `EntityType` renderer cache fixing `BadOptimizations` + `ModernFix` `LoadingCache` miss loop |
| [`entity.shared_flags_mirror`](#entityshared_flags_mirror) | `R1` | **`RFC-012`** (M2) | Active | Primitive `byte` mirror of `Entity` shared flags (`0%` `isCurrentlyGlowing` CPU) + `HumanoidModel` `cos` reuse |
| [`compat.sodium.matrix_rotate_zyx`](#compatsodiummatrix_rotate_zyx) | `R2` | **`RFC-013`** (M2) | Active (`sodium 0.9.x`) | 1-/2-axis specialized `rotateZYX` with direct `VarHandle` writes (`2.01×` JMH, `+9.04%` isolated `W1_draw`) |
| [`compat.fabric.block_model_fast_path`](#compatfabricblock_model_fast_path) | `R3` | **`RFC-014`** (M2) | Active (`fabric-renderer-api-v1`) | Bypasses FRAPI `MutableMeshImpl` (`2.3 GiB → 0`) for pure-vanilla block models on item frames/displays |
| [`compat.sodium.multi_quad_batch`](#compatsodiummulti_quad_batch) | `R3` | **`RFC-015`** (M2) | Active (`sodium 0.9.x`) | 3-axis cardinal normal reuse, cross-call normal cache, and multi-quad direct batching for items & block models |

---

## `particle.light_cache`

> **Quick Summary (Plain English):** Caches each particle's block/sky light value until the particle enters a different block cell or world lighting changes, avoiding millions of `BlockPos` allocations and light-engine queries per second.

| Property | Value |
|---|---|
| **Feature ID** | `particle.light_cache` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None *(depended on by [`render.weather_column_cache`](Opt-Core-Rendering-and-Staging#renderweather_column_cache))* |

### How Vanilla Behaves
On every rendered frame for every active particle, `Particle.getLightCoords(float)` allocates `BlockPos.containing(this.x, this.y, this.z)`, checks `level.hasChunk(...)`, and queries `LightCoordsUtil.getLightCoords(level, pos)`.

### Why That Is Slow
At `1,000+` FPS with hundreds or thousands of active particles, most particles stay inside the same integer `(bx, by, bz)` block cell across dozens of frames while world lighting is unchanged, causing massive `BlockPos` allocation churn and redundant light lookups.

### How IJWFPS Improves It
Maintains a monotonic `long ijwfps$lightEpoch` on `ClientLevel` that increments on every client block mutation, light update, chunk load/replace/unload, and biome update. Each `Particle` caches `(bx, by, bz, lightEpoch, lightValue)` and returns immediately in `O(1)` on hits; misses query via `RenderThreadStack.acquireMutableBlockPos()` with zero heap allocation.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ClientLevelLightEpochMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ClientLevelLightEpochMixin.java) (`pollLightUpdates`, `setBlock`, `setServerVerifiedBlockState`, `sendBlockUpdated`, `setBlocksDirty`, `unload`)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ClientChunkCacheLightEpochMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ClientChunkCacheLightEpochMixin.java) (`onLightUpdate`, `replaceWithPacketData`, `drop`, `replaceBiomes`)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ParticleLightCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/particle_light_cache/ParticleLightCacheMixin.java) (`@Overwrite getLightCoords`)
- **Core Helpers & Bridges:** `RenderThreadStack`, [`src/main/java/com/ijwfps/bridge/render/ClientLevelLightEpoch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/ClientLevelLightEpoch.java).
- **Vanilla Parity & Safety Guards:**
  - Every client light, block-state, and chunk lifecycle hook bumps `lightEpoch`; unloaded chunks return `LightCoordsUtil.FULL_SKY` matching vanilla; non-epoch levels still avoid `BlockPos` allocation without caching.
  - Also shared as the invalidation epoch for [`render.weather_column_cache`](Opt-Core-Rendering-and-Staging#renderweather_column_cache).
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), [`src/test/java/com/ijwfps/DifferentialPropertiesTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/DifferentialPropertiesTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Particle Baseline):** Contributes jointly to V4 release `W3_particles_active` (`1,235.8 → 1,888.9 FPS`, `+52.8%`, render allocs `432.5 → 138.8 MiB/s`, `-67.9%`).

---

## `particle.single_quad_fast`

> **Quick Summary (Plain English):** Reuses a single Render-thread `Quaternionf` scratch object during particle billboard extraction instead of allocating a new `Quaternionf` for every particle on every frame.

| Property | Value |
|---|---|
| **Feature ID** | `particle.single_quad_fast` |
| **Domain / Risk Band** | `D6` (`d6`) · `R1` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Every `SingleQuadParticle.extract(...)` call allocates `new Quaternionf()` on the heap solely to hold the facing rotation before copying its 4 floats into `QuadParticleRenderState`.

### Why That Is Slow
In dense particle scenes (JEP 520 measured `10.23M` particle extractions/3s in `W3_particles_active`), allocating a 32-byte `Quaternionf` per particle per frame creates heavy young-generation churn.

### How IJWFPS Improves It
Uses a single non-destructive `@Redirect` substituting `new Quaternionf()` with `RenderThreadStack.acquireScratchQuat().identity()`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/particle_single_quad_fast/SingleQuadParticleFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/particle_single_quad_fast/SingleQuadParticleFastMixin.java) (`@Redirect` on `NEW Quaternionf` in `extract`)
- **Core Helpers:** `RenderThreadStack`.
- **Vanilla Parity & Safety Guards:** Always resets `.identity()` before returning; falls back to `new Quaternionf()` if called off the Render thread; preserves Sodium's `TextureSheetParticleMixin.sodium$tickSprite`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Particle Baseline):** Eliminated `Quaternionf` extraction allocations so effectively that `RFC-007` could not beat `3.5.0` and was retired in M1 (`M1_GATE4_REPORT.md`). Contributes jointly to `W3_particles_active` (`+52.8%` FPS, `-67.9%` render allocs).

---

## `entity.vanilla_model_part_compile`

> **Quick Summary (Plain English):** Accelerates vanilla entity cube rendering (when Sodium and Iris are not installed) with zero-allocation scalar math and single-reservation 36-byte vertex batching.

| Property | Value |
|---|---|
| **Feature ID** | `entity.vanilla_model_part_compile` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Auto-disabled when `sodium` or `iris` is installed (`conflictsWith: ["sodium", "iris"]`) |
| **Dependencies (`dependsOn`)** | [`render.vanilla_buffer_builder`](Opt-Core-Rendering-and-Staging#rendervanilla_buffer_builder), [`render.vanilla_vertex_math`](Opt-Core-Rendering-and-Staging#rendervanilla_vertex_math) |

### How Vanilla Behaves
Without Sodium, `ModelPart.Cube.compile` allocates temporary `Vector3f` objects for normal and position transforms, reloads matrix elements per vertex, and calls virtual `VertexConsumer.addVertex` 24 times per cube.

### Why That Is Slow
Per-cube `Vector3f` allocations, per-vertex `ByteBufferBuilder.reserve(36)` calls, and virtual dispatch dominate entity CPU in vanilla-renderer mode.

### How IJWFPS Improves It
Hoists all 12 affine `Matrix4f` + 9 `Matrix3f` floats once per cube, computes scalar `fma`/`invsqrt` transforms with zero allocations, caches `ijwfps$vertexCount` per `Cube`, and reserves all vertices in ONE `ijwfps$reserveEntityBatch(totalVerts)` call—writing 36-byte `ENTITY` vertices directly via `MemoryUtil` (including unwrapped `SpriteCoordinateExpander` UV mapping).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/vanilla_model_part_compile/ModelPartCubeCompileFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/vanilla_model_part_compile/ModelPartCubeCompileFastMixin.java) (`@Overwrite compile`)
- **Bridges:** `BufferBuilderBatchWriter`, `PoseStackPoseAccessor`.
- **Vanilla Parity & Safety Guards:** Hard-disabled via `conflictsWith("sodium", "iris")`; falls back to scalar-transformed `buffer.addVertex(...)` for non-batch or big-endian consumers; verified byte-for-byte against `DefaultVertexFormat.ENTITY`.
- **Covering Tests:** [`src/test/java/com/ijwfps/VertexConsumerMathParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/VertexConsumerMathParityTest.java) (`entityBatchBinaryLayoutMatchesVanillaBufferBuilder`, `scalarVertexTransformsMatchJomlAndPoseStack`).

</details>

### Measured Impact
- **Jointly Measured (True Vanilla-Only Matrix):** Active when running without Sodium/Iris (`V4_RELEASE_REPORT.md` `v4_release_vanilla_only`: `W2_entities` `213.6 → 330.4 FPS` `+54.7%`, `W1_draw` `476.8 → 605.0 FPS` `+26.9%`).

---

## `compat.sodium.entity_batch`

> **Quick Summary (Plain English):** Batches an entire `ModelPart`'s cuboids straight into `BufferBuilder` in one reservation—bypassing Sodium's per-cuboid `CallbackInfo`, `ThreadLocal` `MemoryStack` push, and intermediate staging copy.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.entity_batch` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) |

### How Vanilla / Companion Mods Behave
Sodium's `CubeMixin` injects a cancellable `@Inject(HEAD)` onto every `ModelPart.Cube.compile`, allocating a `CallbackInfo`, calling `VertexConsumerUtils.convertOrLog(buffer)` per cuboid, pushing LWJGL `MemoryStack.stackPush()` (`ThreadLocal.getEntry()`), emitting into stack memory, and `memCopy`ing into `BufferBuilder`.

### Why That Is Slow
In V3 profiling, per-cuboid `CallbackInfo` (`1,918.4 MB`!), `ThreadLocal` `MemoryStack` overhead, redundant `convertOrLog`, and intermediate stack-to-buffer copies consumed **`17.0%` + `2.8%`** of Render CPU in dense mob scenes.

### How IJWFPS Improves It
Intercepts one level higher at `ModelPart.compile`: uses an ASM `postApply` getter (`AsmPostApplyHooks.rewriteSodiumCubeGetter`) to read Sodium's `ModelCuboid` field directly, caches `Cube[]` / `ModelCuboid[]` / `totalVisibleVertices` per `ModelPart`, converts `VertexConsumer` and `ColorARGB.toABGR(color)` once, and reserves ALL visible vertices for the entire `ModelPart` in a single `ijwfps$reserveRawDirect(...)` call—calling `prepareNormalsIfChanged(pose)` once and writing straight into `ByteBufferBuilder`. Non-direct writers batch up to `8 KiB` on a single cached `RenderThreadStack` frame.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumCubeAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumCubeAccessMixin.java) (`priority = 1100`, ASM-rewritten getter)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumEntityRendererFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumEntityRendererFastMixin.java) (`@Overwrite renderCuboid` + batch emitter registration)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumModelPartCompileFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_entity_batch/SodiumModelPartCompileFastMixin.java) (`priority = 1100`, `@Overwrite ModelPart.compile`)
- **Core / ASM & Bridges:** `RenderThreadStack`, `AsmPostApplyHooks.rewriteSodiumCubeGetter`, [`src/main/java/com/ijwfps/bridge/render/IjwfpsSodiumCubeAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/IjwfpsSodiumCubeAccess.java), [`src/main/java/com/ijwfps/bridge/render/IjwfpsSodiumEntityBatch.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/IjwfpsSodiumEntityBatch.java), `DirectBufferBuilderAccess`.
- **Vanilla Parity & Safety Guards:**
  - If `AsmPostApplyHooks` cannot locate Sodium's `ModelCuboid` field (logs `WARN`, stub returns `null`) or if any guard fails (`writer == null`, `cuboids == null`), falls back cleanly to per-cube `cubesArr[i].compile(...)`.
  - Rebuilds cached arrays if `cubes.size()` changes; `MemoryStack` pointer restored in `try/finally`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), FLIP 1.7 `golden_w2_entities.png` (`flipMean = 0.001084`, `99.66%` exact `0`).

</details>

### Measured Impact
- **V3 Phase 3 Profiling (`V3_PERFORMANCE_REPORT.md`):** Dropped `ModelPart$Cube.compile` `CallbackInfo` **`1,918.4 MB → 0 MB`** and cut `EntityRenderer.renderCuboid` CPU from `17.0% + 2.8%` down to `2.48%` Render JFR.
- **Final V4 Release (`W2_entities`, `STACK_NO_IJW → STACK_V4`):** Contributes jointly to **`321.6 → 515.8 FPS` (`+60.4%`, `1%` low `+48.5%`)**.

---

## `compat.sodium.baked_model_encoder`

> **Quick Summary (Plain English):** Writes Sodium baked item/block quads directly into `BufferBuilder` with an unrolled 4-vertex loop and once-per-quad normal transform, eliminating `MemoryStack` staging copies and per-vertex switch dispatch.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.baked_model_encoder` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (V3 Foundation) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) *(depended on by [`compat.sodium.multi_quad_batch`](#compatsodiummulti_quad_batch))* |

### How Vanilla / Companion Mods Behave
Sodium's `BakedModelEncoder.writeQuadVertices` pushes a `MemoryStack` frame, allocates 144 bytes, loops `0..3` calling switch-indexed `BakedQuadView` getters, recomputes color and face normal per vertex, and copies into `VertexBufferWriter`.

### Why That Is Slow
Every single quad on held items, dropped items, item frames, block displays, and falling blocks pays `ThreadLocal` `MemoryStack` overhead, a staging `memCopy`, per-vertex switch dispatch, and `4×` redundant face-normal transforms.

### How IJWFPS Improves It
Reserves 4 `EntityVertex` vertices straight inside `BufferBuilder` via `DirectBufferBuilderAccess` (falling back to cached `RenderThreadStack` for wrapped consumers). For standard `BakedQuad`s when `!USE_COLOR_MULTIPLICATION`, unrolls all 4 vertices reading `position0..3()` and `packedUV0..3()` directly and hoists `emission`, `ColorARGB.toABGR`, and face-normal transformation once per quad.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_baked_model_encoder/SodiumBakedModelEncoderFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_baked_model_encoder/SodiumBakedModelEncoderFastMixin.java) (`@Overwrite writeQuadVertices`, publishes `USE_COLOR_MULTIPLICATION`)
- **Core Helpers & Bridges:** `RenderThreadStack`, `DirectBufferBuilderAccess`, `IjwfpsSodiumEntityBatch`.
- **Vanilla Parity & Safety Guards:** Preserves Sodium's full `USE_COLOR_MULTIPLICATION` and generic `BakedQuadView` loops for custom/modded quads; exact 36-byte `EntityVertex` layout; version-gated to `sodium >=0.9.0 <0.10.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Entity/Item Baseline):** Contributes jointly to `W1_draw`, `W2_entities`, and `W4_gui_tooltip`, and serves as the foundation beneath [`compat.sodium.multi_quad_batch`](#compatsodiummulti_quad_batch) (`RFC-015`).

---

## `compat.sodium.quad_particle_batch`

> **Quick Summary (Plain English):** Emits an entire particle layer's quads straight into `BufferBuilder` in a single reservation while caching the camera-facing rotated basis vectors shared by >95% of billboard particles—working on **both** Sodium and Vanilla.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.quad_particle_batch` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (**`RFC-006`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (`requiresMods: []` — works on BOTH Sodium and Vanilla despite its `compat.sodium.*` ID!) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) |

### How Vanilla / Companion Mods Behave
`QuadParticleRenderState.buildLayer` iterates `Storage` via a `ParticleConsumer` lambda calling `renderRotatedQuad` per particle. With Sodium installed, Sodium's cancellable `@Inject(HEAD)` on `renderRotatedQuad` allocated a `CallbackInfo` and pushed `MemoryStack` (`ThreadLocal.get`) on every single particle (`10,230,694` calls/3s = **`740.3 ms` = `24.7%` Render CPU** in `W3_particles_active`)—and had also silently shadowed IJWFPS `3.5.0`'s old `SodiumQuadParticleRenderFastMixin`!

### Why That Is Slow
Per-particle `CallbackInfo`, `MemoryStack` `ThreadLocal.get` (`4.01%` CPU), `VertexBufferWriter.push` copies, and recomputing full quaternion-to-4-corner rotations for every particle even though >95% of billboard particles share the exact same camera-facing quaternion.

### How IJWFPS Improves It
Intercepts one level higher at `QuadParticleRenderState.buildLayer` (replacing and deleting `3.5.0`'s dead mixin). Reserves all `count × 4` vertices in ONE `ijwfps$reserveRawDirect(count << 2, DefaultVertexFormat.PARTICLE)` call, walks `Storage`'s flat primitive `floatValues[]` and `intValues[]` directly, caches the normalized rotated X/Y basis vectors `(ux, uy, uz)` and `(vx, vy, vz)` across consecutive identical quaternions, and writes 28-byte `PARTICLE` vertices straight into memory via `DirectVertexFormats.putParticleVertex`.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/quad_particle_batch/QuadParticleBuildLayerMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/quad_particle_batch/QuadParticleBuildLayerMixin.java) (`@Inject(HEAD, cancellable=true)` on `buildLayer`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/QuadParticleBatchEmitter.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/QuadParticleBatchEmitter.java), `DirectVertexFormats`, `QuadParticleStorageAccess`, `DirectBufferBuilderAccess`.
- **Vanilla Parity & Safety Guards:**
  - `DirectVertexFormats.PARTICLE_FORMAT_VALID` validates little-endian order, `28`-byte stride, and exact offsets (`POSITION@0, UV0@12, COLOR@20, UV2@24`).
  - Wrapped/custom `VertexConsumer`s return `false` and fall through verbatim to vanilla/Sodium `buildLayer`.
  - Handles both unit and non-unit quaternions via `invNorm = 1.0F / (xx + yy + zz + ww)`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc006QuadParticleBatchEmitterMatchesVanillaVertexOutput` — 250 `jqwik` tries), [`src/test/java/com/ijwfps/Tier1To3ParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/Tier1To3ParityTest.java) (1,000 unit & non-unit quaternions).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M1MicroBenchmarks`, 2,048 particles):** **`1.64×`** pure emit speedup over Sodium-style per-particle rotation.
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W3_particles_active`):** `1,833.7 → 1,874.2 FPS` (Gate 4 mean `1,894.8 FPS`, **`+2.2%` to `+3.3%` isolated FPS**).
- **M1 Gate 4 (`W3_particles_active`, `n = 5`, `STACK_350 → STACK_V4`):** **`1,476.08 → 1,894.76 FPS` (`+28.36%` `WIN_99`, 1% low `+35.6%`, CO-p99 `-28.1%`)**.

---

## `particle.air_collision_fast_path`

> **Quick Summary (Plain English):** Tracks each particle's bounding box as 6 primitive numbers and checks directly whether the swept chunk cells are empty air before allocating vanilla's heavy `BlockCollisions` machinery—slashing particle allocation rates by over half.

| Property | Value |
|---|---|
| **Feature ID** | `particle.air_collision_fast_path` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (**`RFC-008`**, Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
In Minecraft `26.4`, `Particle.move` delegates to the `Entity.collideBoundingBox(CollisionContext, ...)` overload (not optimized by Lithium `0.27.x`), allocating `Vec3`, `BlockCollisions`, `Shapes.create`, and `AABB.move` on every physics particle tick even when the particle moves through completely open air.

### Why That Is Slow
Phase 1 JEP 520 measured `300K–348K` `Particle.move` calls/3s (`89–104 ms`, `3.0–3.5%` Render CPU) plus **`500–912 MiB/trial`** of heap allocations across `W1`, `W2`, `W3`, `W4`, and `W13`.

### How IJWFPS Improves It
Mirrors `Particle`'s `AABB` as 6 primitive doubles with lazy `AABB` materialization on `getBoundingBox()`. Using MixinExtras `@WrapMethod` (zero `CallbackInfo` allocation!), `ParticleAirCollision.hasNoBlockCollisions(...)` scans the exact swept `BlockCollisions` `Cursor3D` integer bounds (`span <= 4`) directly inside `LevelChunkSection`s—skipping `hasOnlyAir()`, `isAir()`, corner cells, non-large outer face cells, non-moving-piston edges, and interior water/lava. If clear, updates the 6 bounds and `(x, y, z, onGround = false)` with zero heap allocation.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/particle_air_collision/ParticleAirCollisionMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/particle_air_collision/ParticleAirCollisionMixin.java) (`setBoundingBox`, `getBoundingBox`, `@WrapMethod move`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/render/ParticleAirCollision.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/ParticleAirCollision.java)
- **Vanilla Parity & Safety Guards:**
  - Soundness-first: ANY non-air/non-water/non-lava interior block, large outer collision shape (fences/walls), moving piston on edge, span `> 4`, or non-`LevelChunk` `BlockGetter` immediately delegates verbatim to `original.call(xa, ya, za)` (materializing `this.bb` first).
  - `ClassValue<Boolean> USES_STANDARD_BB` delegates unconditionally to vanilla for any particle subclass overriding `getBoundingBox()`, `setBoundingBox(AABB)`, or `setLocationFromBoundingbox()`.
  - S1 tuning converted `@Inject(HEAD, cancellable=true)` → `@WrapMethod`, eliminating `41.4 MiB` of `CallbackInfo` allocations.
- **Covering Tests:** [`src/test/java/com/ijwfps/M1FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M1FeaturesParityTest.java) (`rfc008ParticleStandardBoundingBoxDetectorRecognizesOverrides`).

</details>

### Measured Impact
- **M1 Isolated LOO (`M1_GATE4_REPORT.md`, `W3_particles_active`):** `1,827.4 → 1,874.2 FPS` (**`+2.6%` FPS**), `1%` low **`253.8 → 319.6` (`+25.9%`)**, CO-p99 **`-24%`**, render allocations **`282.5 → 118.5 MiB/s` (`-58.1%`)**—the primary M1 frame-pacing driver on `W3`!

---

## `compat.sodium.vertex_serializer_cache`

> **Quick Summary (Plain English):** Adds a lock-free 16-slot direct-mapped identity cache in front of Sodium's `StampedLock`-protected vertex serializer registry.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.vertex_serializer_cache` |
| **Domain / Risk Band** | `D6` (`d6`) · `R1` (V3 Foundation; upgraded to 16-slot direct-mapped in `3.5.0`) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
Whenever Sodium converts vertices between two `VertexFormat`s, `VertexSerializerRegistryImpl.get(src, dst)` acquires a `StampedLock.readLock()` and probes a hash map.

### Why That Is Slow
Repeated lock acquisition and map hashing across alternating entity, GUI, particle, and text vertex formats adds avoidable Render-thread synchronization cost (and earlier 2-slot caches thrashed when more than 2 pairs alternated).

### How IJWFPS Improves It
Places a lock-free 16-slot `CachedPair[]` table (indexed by `((identityHashCode(src) * 31) ^ identityHashCode(dst)) & 15`) ahead of Sodium's registry, returning immediately on pointer equality (`hit.src == src && hit.dst == dst`).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_vertex_serializer_cache/SodiumVertexSerializerCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_vertex_serializer_cache/SodiumVertexSerializerCacheMixin.java) (`@Inject(RETURN)` on `registerSerializer`, `@Overwrite get`)
- **Vanilla Parity & Safety Guards:** `CachedPair` is an immutable Java `record` (safe publication under the Java Memory Model); `registerSerializer` clears all 16 slots so late-registered serializers take effect immediately; version-gated to `sodium >=0.9.0 <0.10.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java).

</details>

### Measured Impact
- **Jointly Measured (V3/V4 Client Baseline):** Contributes cleanly across multi-format scenes (`W1_draw`, `W2_entities`, `W4_gui_tooltip`).

---

## `entity.renderer_lazy_cache`

> **Quick Summary (Plain English):** Caches each `EntityType`'s resolved `EntityRenderer` on first lookup with zero `instanceof` overhead on cache hits, fixing a silent cache-miss bug between `BadOptimizations` and `ModernFix` while also speeding up vanilla mode.

| Property | Value |
|---|---|
| **Feature ID** | `entity.renderer_lazy_cache` |
| **Domain / Risk Band** | `D6` (`d6`) · `R1` (**`RFC-009`**, Milestone M2) |
| **Environment** | Client only |
| **Companion Conditions** | Always active (interoperates above `BadOptimizations` and `ModernFix`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
`BadOptimizations` (`priority = 700`) populates its `EntityType` renderer cache by iterating `renderers.entrySet()` at reload time. When `ModernFix` is installed, it replaces `renderers` with a lazy Guava `LoadingCache` whose `entrySet()` is initially empty—causing `BadOptimizations`'s cache to miss forever so every `getRenderer(...)` call falls through into Guava `LoadingCache.get()`.

### Why That Is Slow
Phase 1 JEP 520 measured **`1.31M` calls/3s** (`92.0 ms`) in `W2_entities`, `1.46M` in `W3` (`1.84%` total CPU), `3.01M` in `W6`, and `2.09%` total CPU in `W13`.

### How IJWFPS Improves It
Wraps both `getRenderer(Entity)` and `getRenderer(EntityRenderState)` at `priority = 1100` (above BadOptimizations `700` and ModernFix `1000`). On the hot hit path, checks ONLY `this.ijwfps$cachedEpoch == epoch ? this.ijwfps$cachedRenderer : null`—a single field comparison with **zero `instanceof` checks**. Skin-dispatched avatars (`AbstractClientPlayer`, `ClientMannequin`, `AvatarRenderState`) are filtered out strictly on cache misses so they are never stored in the `EntityType` slot.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_renderer_lazy_cache/EntityTypeRendererCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_renderer_lazy_cache/EntityTypeRendererCacheMixin.java) (`EntityTypeRendererCache` slot)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_renderer_lazy_cache/EntityRenderDispatcherLazyCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_renderer_lazy_cache/EntityRenderDispatcherLazyCacheMixin.java) (`priority = 1100`, `@WrapMethod` on both `getRenderer` overloads, `@Inject(HEAD)` on `onResourceManagerReload`)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/entity/EntityTypeRendererCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/entity/EntityTypeRendererCache.java)
- **Vanilla Parity & Safety Guards:**
  - Each dispatcher allocates a unique epoch from `AtomicInteger`; `onResourceManagerReload` bumps the epoch and explicitly nulls every tracked `EntityType` cache slot (preventing old renderer/model retention across reloads).
  - Players and mannequins always delegate to `original.call(...)` for per-skin dispatch.
- **Covering Tests:** [`src/test/java/com/ijwfps/RegistryAndHygieneTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/RegistryAndHygieneTest.java), Layer 5A `2×` reload check.

</details>

### Measured Impact
- **M2 S1 JFR (`M2_GATE4_REPORT.md`, `W4_gui_tooltip`):** Moving avatar `instanceof` checks to the miss path cut `getRendererCachedEntity` CPU **`11×`** (`2.41% → 0.21%`).
- **M2 Isolated LOO (`W1_draw`):** Disabling `RFC-009` regressed `W1_draw` by **`-4.92%` FPS** (`-55 FPS` in `2/2` trials) and **`-9.5%` 1% low**.

---

## `entity.shared_flags_mirror`

> **Quick Summary (Plain English):** Mirrors each entity's shared status bitmask (fire, sneaking, sprinting, glowing, etc.) into a primitive `byte` field to avoid `SynchedEntityData` lookups and `Byte` unboxing, and reuses identical `Mth.cos` leg/arm animation results in `HumanoidModel`.

| Property | Value |
|---|---|
| **Feature ID** | `entity.shared_flags_mirror` |
| **Domain / Risk Band** | `D6` (`d6`) · `R1` (**`RFC-012`**, Milestone M2) |
| **Environment** | Common + Client (`3` common mixins + `1` client mixin) |
| **Companion Conditions** | Always active |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Every `Entity.getSharedFlag(int)` and `LivingEntity.isCurrentlyGlowing()` call looks up `SynchedEntityData.itemsById[0]`, unboxes `Byte`, checks `level().isClientSide()` twice, and on the server probes `activeEffects.containsKey(MobEffects.GLOWING)` even when the entity has no status effects. Separately, `HumanoidModel.setupAnim` evaluates `Mth.cos(walkPos * 0.6662F + PI)` and `Mth.cos(walkPos * 0.6662F)` twice each (once for arms, again for legs).

### Why That Is Slow
Phase 1 JEP 520 measured `LivingEntity.isCurrentlyGlowing` at **`1.09M` calls/3s** (`108.7 ms`, `1.61%` total CPU) in `W3`, `1.03M` in `W6`, `907K` in `W1`, and `1.59%` in `W13`, plus `0.8–0.9%` in `SynchedEntityData.getItem` and `1.37–1.75%` in `HumanoidModel.setupAnim`.

### How IJWFPS Improves It
1. **Zero-Padding `byte` Mirror:** Mirrors `DATA_SHARED_FLAGS_ID` (accessor ID `0`) in `byte ijwfps$sharedFlags` on `Entity` (fitting existing object padding). `getSharedFlag` becomes one bit test, and `LivingEntity.isCurrentlyGlowing` checks `isClientSide()` once and guards `activeEffects.containsKey` with `!activeEffects.isEmpty()`.
2. **Exact `HumanoidModel` `cos` Reuse:** Caches the first two `Mth.cos` results in `HumanoidModel.setupAnim` and returns the bit-identical floats for the two duplicate calls.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/EntitySharedFlagsMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/EntitySharedFlagsMixin.java) (common)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/SynchedEntityDataSharedFlagsMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/SynchedEntityDataSharedFlagsMixin.java) (common)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/LivingEntityGlowingFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/LivingEntityGlowingFastMixin.java) (common)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/HumanoidModelAnimFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/shared_flags_mirror/HumanoidModelAnimFastMixin.java) (client)
- **Bridges:** [`src/main/java/com/ijwfps/bridge/entity/EntitySharedFlagsAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/entity/EntitySharedFlagsAccess.java)
- **Vanilla Parity & Safety Guards:**
  - Synchronizes `ijwfps$sharedFlags` across ALL 4 mutation entry points (`Entity.setSharedFlag`, `Entity.onSyncedDataUpdated`, `SynchedEntityData.set`, `SynchedEntityData.assignValue`), staying exact even when modded entities write directly to `SynchedEntityData`.
  - `HumanoidModel` `cos` reuse is float-bit-exact (`Float.floatToRawIntBits`).
- **Covering Tests:** [`src/test/java/com/ijwfps/M2FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M2FeaturesParityTest.java) (`rfc012HumanoidWalkCosReuseIsBitExact` — 1,000 `jqwik` tries; `rfc012EntityInstanceLayoutCheckViaJol`).

</details>

### Measured Impact
- **M2 JFR (`M2_GATE4_REPORT.md`):** `LivingEntity.isCurrentlyGlowing` dropped from **`1.14%–2.29% → 0.0%` CPU**.
- **M2 Isolated LOO:** Disabling `RFC-012` dropped `W1_draw` **`-4.30%`** (`n = 3`) and increased `W3_particles_active` allocations **`+11.7%`** (`126.8 → 141.7 MiB/s`).

---

## `compat.sodium.matrix_rotate_zyx`

> **Quick Summary (Plain English):** Specializes Sodium's `MatrixHelper.rotateZYX` for 0-, 1-, and 2-axis limb rotations—computing trigonometry once for both the pose and normal matrices instead of running full 3-axis rotations twice.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.matrix_rotate_zyx` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (**`RFC-013`**, Milestone M2) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
Sodium's `ModelPartMixin` calls `MatrixHelper.rotateZYX(pose, zRot, yRot, xRot)`, which unconditionally calls `pose.pose().rotateZYX(z, y, x)` AND `pose.normal().rotateZYX(z, y, x)`—evaluating 6 `sin`/`cos` pairs (`12` trig/sqrt operations) and two full 3-axis matrix multiplies even though ~70% of mob limbs rotate around only 1 axis and ~20% around 2 axes.

### Why That Is Slow
Phase 1 JEP 520 measured **`5.78M` calls/3s** in `W1_draw` (`6.32%` self CPU), **`5.76M` calls/3s** in `W2_entities` (`5.23%` self CPU), and `5.81%` self CPU in `W4_gui_tooltip`.

### How IJWFPS Improves It
`FastMatrixRotate.rotateZYX` exits immediately when all 3 angles are `0`, dispatches specialized 1-axis fast paths (`rotateXBoth`, `rotateYBoth`, `rotateZBoth`) computing `sin`/`cosFromSin` **once** and updating both `Matrix4f` and `Matrix3f` simultaneously, and for 2-/3-axis cases builds `R = Rz * Ry * Rx` once skipping zero axes. Reads `Matrix4f.mXX()` directly and writes `Matrix4f` fields + `properties` bitmask via `static final VarHandle`s while outlining cold non-affine/perspective rows.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_matrix_rotate_zyx/SodiumMatrixRotateZyxMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_matrix_rotate_zyx/SodiumMatrixRotateZyxMixin.java) (`@WrapMethod` on `MatrixHelper.rotateZYX`)
- **Core Helpers:** [`src/main/java/com/ijwfps/core/render/FastMatrixRotate.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/FastMatrixRotate.java)
- **Vanilla Parity & Safety Guards:**
  - Falls back automatically to standard JOML `rotateX/Y/Z/ZYX` if `VarHandle` lookup into `Matrix4f` ever fails.
  - Preserves exact JOML `Matrix4f.properties()` bitmasks across identity, translation, orthonormal affine, non-orthonormal affine, and perspective matrices.
- **Covering Tests:** [`src/test/java/com/ijwfps/M2FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M2FeaturesParityTest.java) (`rfc013DirectMat4VarHandlesAreActiveOnJava25`, `rfc013RotateZyxMatchesJomlExactPropertiesAndTolerance` — **10,000 `jqwik` tries** across 5 matrix kinds × 8 axis masks).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M2MicroBenchmarks`, 1,024 ops, 70/20/10% 1-/2-/3-axis mix):** `38.39 → 19.09 µs/op` (**`2.01×` faster**, `0 B/op`).
- **M2 S1 JFR (`W2_entities`):** `rotateZYX` CPU halved **`8.81% → 4.43%` (`-50%`)**.
- **M2 Isolated LOO (`W1_draw`):** Disabling `RFC-013` caused **`REG_99` `-8.29% [-12.10%, -4.54%]`** (equivalent to **`+9.04%`** isolated FPS win!).

---

## `compat.fabric.block_model_fast_path`

> **Quick Summary (Plain English):** Detects standard vanilla block models on item frames, block displays, minecarts, and falling blocks and sends them straight down the fast vanilla/Sodium path instead of letting Fabric Renderer API allocate gigabytes of temporary `MutableMeshImpl` objects every few seconds.

| Property | Value |
|---|---|
| **Feature ID** | `compat.fabric.block_model_fast_path` |
| **Domain / Risk Band** | `D6` (`d6`) · `R3` (**`RFC-014`**, Milestone M2) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `fabric-renderer-api-v1` (`>=18.0.0 <19.0.0`) |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
`fabric-renderer-api-v1` overwrites `BlockStateModelWrapper.update`, routing every item frame, block display, minecart, and falling block through `setupMesh()` + `emitQuads()`—allocating a new `MutableMeshImpl` and `immutableCopy()` on every frame and bypassing Sodium's fast `BakedModelEncoder`.

### Why That Is Slow
Phase 1 JFR measured **`1,789.3 MiB/trial`** (reaching **`2,327.7 MiB`** in M2 S1 JFR) of `MutableMeshImpl.ensureCapacity` + `immutableCopy` allocations in `W2_entities` plus `250 MiB/trial` in `W13_anim_audio`.

### How IJWFPS Improves It
Caches a 1-byte purity flag on each `BlockStateModelWrapper` via `PureVanillaBlockModelDetector.isPureVanilla(this.model)` using strict exact-class checks (`SingleVariant`, `WeightedVariants`, `MultiPartModel`, `SimpleModelWrapper`, and plain `QuadCollection`—rejecting `MeshQuadCollection` and any custom subclass!). Pure-vanilla models execute vanilla's `setupModel` + `collectParts` + `updateTints` directly, feeding straight into [`compat.sodium.multi_quad_batch`](#compatsodiummulti_quad_batch).

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/SingleVariantAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/SingleVariantAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/WeightedVariantsAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/WeightedVariantsAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/MultiPartModelAccessMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/MultiPartModelAccessMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/FabricBlockStateModelWrapperFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/fabric_block_model_fast_path/FabricBlockStateModelWrapperFastMixin.java) (`priority = 1100`, `@WrapMethod` on `update`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/PureVanillaBlockModelDetector.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/PureVanillaBlockModelDetector.java), [`src/main/java/com/ijwfps/bridge/render/VanillaBlockModelAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/render/VanillaBlockModelAccess.java).
- **Vanilla Parity & Safety Guards:**
  - Any custom/modded FRAPI model, `MeshQuadCollection`, or depth `> 16` caches `-1` and delegates verbatim to `original.call(...)` (FRAPI's mesh pipeline).
  - Reload-safe because `BlockStateModelWrapper` instances are reconstructed on model reload; version-gated to `fabric-renderer-api-v1 >=18.0.0 <19.0.0`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M2FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M2FeaturesParityTest.java) (`rfc014PureVanillaDetectorAcceptsPlainSimpleModelAndRejectsCustomModels`).

</details>

### Measured Impact
- **M2 JFR Allocations (`M2_GATE4_REPORT.md`, `W2_entities`):** `MutableMeshImpl` allocations dropped **`2,327.7 MiB → 0.0 MiB` (`-100%`)**.
- **M2 Isolated LOO (`W2_entities`):** Disabling `RFC-014` dropped FPS **`-4.65%`** and spiked render allocations **`+59.0%`** (`327.1 → 520.1 MiB/s`).

---

## `compat.sodium.multi_quad_batch`

> **Quick Summary (Plain English):** Halves entity face-normal math by computing 3 orthogonal axes and flipping their opposites, caches normals across identical GUI/item-frame poses, and batches multi-quad items and block models into single direct `BufferBuilder` reservations.

| Property | Value |
|---|---|
| **Feature ID** | `compat.sodium.multi_quad_batch` |
| **Domain / Risk Band** | `D6` (`d6`) · `R3` (**`RFC-015`**, Milestone M2) |
| **Environment** | Client only |
| **Companion Conditions** | Requires `sodium` (`>=0.9.0 <0.10.0`) |
| **Dependencies (`dependsOn`)** | [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access), [`compat.sodium.baked_model_encoder`](#compatsodiumbaked_model_encoder) |

### How Vanilla / Companion Mods Behave
Sodium's `EntityRenderer.prepareNormalsIfChanged` compares normal matrices via `Matrix3f.equals(Object)` and transforms all 6 cube face normals independently. Meanwhile, `ItemFeatureRenderer.prepareMainSubmit` and `BlockModelFeatureRenderer.putPartQuads` submit 1 `BakedQuad` at a time—repeating `getVertexBuilder`, `reserveRawDirect(4)`, 12 `Matrix4f` loads, normal transforms, and `SpriteUtil.markSpriteActive` on every quad.

### Why That Is Slow
Phase 1 JFR measured `BakedModelEncoder.ijwfps$emitQuad` at `7.91%` (`W1`), `5.17%` (`W2`), and `5.71%` (`W4_gui`), `EntityRenderer` batch at `5.03–6.16%`, and S1 JFR exposed `5.98%` self CPU in `transformAxis` on `W4_gui_tooltip` recomputing identical GUI/armor-stand pose normals.

### How IJWFPS Improves It
1. **3-Axis Cardinal Normal Reuse (`SodiumEntityRendererNormalsFastMixin`):** Compares `trustedNormals` and all 9 `Matrix3f` floats directly, transforms only 3 orthogonal axes (`UP`, `EAST`, `SOUTH`), and derives the 3 opposite faces (`DOWN`, `WEST`, `NORTH`) via `NormI8.flipPacked(...)`.
2. **Cross-Call Normal Cache (`SodiumMultiQuadBatchEmitter`):** Caches the last `Matrix3f` + `trusted` and lazily computed `±Z`, `±X`, `±Y` packed normals across consecutive item/GUI/armor-stand calls, plus a 1-entry `(lastRawNorm, lastPackedNorm)` hot cache.
3. **Multi-Quad Direct Batching (`ItemFeatureRendererBatchMixin`, `BlockModelFeatureRendererBatchMixin`):** Partitions item quads into contiguous same-`RenderType` runs (skipping `FoilType.SPECIAL` and `size <= 1`), resolves `getVertexBuilder` once per run, reserves `totalQuads × 4` vertices in ONE `ijwfps$reserveRawDirect` call, hoists all 12 `Matrix4f` floats, and deduplicates consecutive `SpriteUtil.markSpriteActive` calls.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/SodiumEntityRendererNormalsFastMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/SodiumEntityRendererNormalsFastMixin.java) (`@WrapMethod prepareNormalsIfChanged`)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/ItemFeatureRendererBatchMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/ItemFeatureRendererBatchMixin.java) (`@WrapMethod prepareMainSubmit`)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/BlockModelFeatureRendererBatchMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/sodium_multi_quad_batch/BlockModelFeatureRendererBatchMixin.java) (`@WrapMethod putPartQuads`)
- **Core Helpers & Bridges:** [`src/main/java/com/ijwfps/core/render/SodiumMultiQuadBatchEmitter.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/SodiumMultiQuadBatchEmitter.java), `DirectBufferBuilderAccess`, `IjwfpsSodiumEntityBatch`.
- **Vanilla Parity & Safety Guards:**
  - Falls back verbatim to `original.call(...)` whenever `USE_COLOR_MULTIPLICATION` is true, `consumer` is not a direct `BufferBuilder` (e.g., `SheetedDecalTextureGenerator` or outlines), `FoilType.SPECIAL` is active, or `reserveRawDirect` returns `0L`.
  - Non-cardinal/angled normals fall through cleanly to `MatrixHelper.transformNormal`; preserves `ARGB.multiply(tintColor, tintLayers[tintIdx])`.
- **Covering Tests:** [`src/test/java/com/ijwfps/M2FeaturesParityTest.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/test/java/com/ijwfps/M2FeaturesParityTest.java) (`rfc015ThreeAxisNormalsMatchMatrixHelperBitExact` — **1,000 `jqwik` tries**).

</details>

### Measured Impact
- **JMH Microbenchmarks (`M2MicroBenchmarks`, 1,024 normal sets):** **`2.03×`** speedup on 3-axis cardinal normal computation.
- **M2 S1 JFR (`W4_gui_tooltip`):** Cross-call `Matrix3f` normal cache dropped `transformAxis` self CPU **`5.98% → 0.00%`**.
- **M2 Isolated LOO (`M2_GATE4_REPORT.md`, `n = 3`):** Disabling `RFC-015` caused **`REG_99` `-5.43% [-9.88%, -1.02%]`** on `W1_draw` and **`REG_95` `-2.80% [-5.20%, -0.40%]`** on `W4_gui_tooltip`.


---

## `threading.entityculling_arbiter`

> **Quick Summary (Plain English):** Lowers EntityCulling's background raytracing thread to minimum priority with Windows EcoQoS and avoids unnecessary stationary-camera raytrace wakeups and 289-chunk Render-thread scans on `<= 6`-core CPUs.

| Property | Value |
|---|---|
| **Feature ID** | `threading.entityculling_arbiter` |
| **Domain / Risk Band** | `D6` (`d6`) · `R2` (**`V5-RFC-002`**, V5 Milestone M1) |
| **Environment** | Client only |
| **Companion Conditions** | `requiresMods: ["entityculling"]` (`>=1.12.0 <2.0.0`) |
| **Dependencies (`dependsOn`)** | [`threading.core_priority_arbiter`](Opt-Client-Loop-and-Scheduling#threadingcore_priority_arbiter) |

### How Vanilla / Companion Mods Behave
`EntityCulling` runs `CullThread` at `NORM_PRIORITY` (5) with a `10 ms` sleep delay woken 20 times/second even when the camera is stationary, and synchronously executes `extractEntityData()` (scanning all entities and a `17×17 = 289` chunk grid) on the Render thread every 5 ticks.

### Why That Is Slow
On 4-core CPUs, `CullThread` contends directly against the Render thread and synchronous 289-chunk scans add periodic Render-thread frame-time spikes.

### How IJWFPS Improves It
Drops `CullThread` to `MIN_PRIORITY` (1) + Windows `EcoQoS`, extends stationary-camera sleep delay to `40 ms` on `<= 6` cores (waking immediately at `10 ms` on any camera motion), and paces stationary same-chunk `extractEntityData()` calls while running immediately on any chunk crossing.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entityculling_arbiter/EntityCullingTaskArbiterMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entityculling_arbiter/EntityCullingTaskArbiterMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entityculling_arbiter/EntityCullingExtractPacingMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entityculling_arbiter/EntityCullingExtractPacingMixin.java)
- **Core Policy:** [`src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/v5/ThreadBudgetPolicy.java).

</details>

---

## `render.entity_pose_and_normal_fastpath`

> **Quick Summary (Plain English):** Eliminates CPU bottlenecks across entity and item submission: replaces the 1-entry normal cache and mispredicted 6-branch normal ladder with a 4-slot L1d normal cache indexed directly by Sodium's precomputed face ordinal, inlines cuboid corner/quad emission and 2-axis rotations below HotSpot C2's `325 B` limit, caches dropped-item bounding boxes, reuses consecutive `RenderType` vertex builders, and flattens `ModelPart` child iteration.

| Property | Value |
|---|---|
| **Feature ID** | `render.entity_pose_and_normal_fastpath` |
| **Domain / Risk Band** | `D6` (`d6`) · `R3` (**`V5-RFC-013`**, V5 Milestone M5) |
| **Environment** | Client only |
| **Companion Conditions** | Active on both Vanilla and Sodium stacks; Sodium cuboid/quad upgrades activate automatically when Sodium is loaded |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla / Companion Mods Behave
Sodium's `EntityRenderer.prepareVertices` (`396 B`) and IJWFPS's `FastMatrixRotate` / `SodiumModelPartCompileFastMixin` exceeded HotSpot C2's `325 B` inline limit, `SodiumMultiQuadBatchEmitter.resolveNormalSlow` evaluated a 6-branch sequential ladder on extruded item quads, `ItemStackRenderState.getModelBoundingBox()` recomputed dropped-item extents every frame, `ModelFeatureRenderer` re-called `getVertexBuilder` (triggering Iris's `ThreadLocal.set` twice per entity), and `ModelPart.render` allocated `children.values().iterator()` even on leaves.

### Why That Is Slow
In entity-dense scenes (`W2_entities`), those exact hot spots accounted for over `40%` of Render-thread CPU (`18.1%` cuboid emission, `9.15%` `resolveNormalSlow`, `8.43%` `rotateZYX`, `3.66%` `ItemStackRenderState.visitExtents`, `2.86%` `getVertexBuilder`, `1.67%` `ModelPart.render`).

### How IJWFPS Improves It
- **4-Slot L1d `CardinalNormalCache` + `ModelQuadFacing` Direct Indexing:** Replaces `resolveNormalSlow` with a single `quadNormals[view.sodium$getNormalFace().ordinal()]` lookup and eliminates limb-to-limb normal cache thrashing.
- **C2-Inlined `SodiumEntityCuboidBatchEmitter`:** Hoists `m00..m32` and `packedOvLg` once per `ModelPart`, preserving 0-ULP right-associative Sodium math in `< 240 B` helpers.
- **Chained `Matrix4f` + 2-Axis `angleZ == 0` `FastMatrixRotate`:** Replaces `VarHandle` writes with direct `Matrix4f` setters + `assume(props)`, adds `rotateYXBoth` for mob heads, and switches `SodiumMatrixRotateZyxMixin` to `@Overwrite`.
- **0-ULP Entity/Item Support Caches:** Identity-caches single-layer `ItemStackRenderState.getModelBoundingBox()`, caches consecutive `RenderType` `VertexConsumer` inside `ModelFeatureRenderer.buildGroup`, and caches flat `ModelPart[]` child arrays.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ItemStackBoundingBoxCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ItemStackBoundingBoxCacheMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ModelFeatureRendererBatchCacheMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ModelFeatureRendererBatchCacheMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ModelPartChildrenArrayMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/ModelPartChildrenArrayMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/MinecraftEntityCacheResetMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_pose_fastpath/MinecraftEntityCacheResetMixin.java)
- **Core & Engine:** [`CardinalNormalCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/CardinalNormalCache.java), [`SodiumEntityCuboidBatchEmitter.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/core/render/SodiumEntityCuboidBatchEmitter.java), [`ItemBoundingBoxCache.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/entity/ItemBoundingBoxCache.java).

</details>

---

## `render.entity_gpu_part_instancing`

> **Quick Summary (Plain English):** Uploads each unique `ModelPart`'s local cuboid mesh to a single static GPU buffer once and submits dense crowds of mobs, villagers, and armor stands as compact `64 B` per-instance transforms instead of transforming and writing hundreds of thousands of `36 B` vertices from CPU every frame.

| Property | Value |
|---|---|
| **Feature ID** | `render.entity_gpu_part_instancing` |
| **Domain / Risk Band** | `D6` (`d6`) · `R5` (**`V5-RFC-015`**, V5 Milestone M5 — experimental build/test) |
| **Environment** | Client only (Vulkan backend; automatic clean no-op on OpenGL fallback) |
| **Companion Conditions** | Works on both Vanilla and Sodium stacks; automatically yields when Iris shader packs/shadow passes are active or when any resource pack overrides vanilla entity core shaders/includes |
| **Dependencies (`dependsOn`)** | None |

### How Vanilla Behaves
Every frame, `ModelFeatureRenderer` traverses every visible entity's `ModelPart` tree on the CPU, transforms all `24` vertices per cuboid (`864 B`), and copies `~11 MB/frame` of dynamic entity vertices into `StagedVertexBuffer` even when dozens of mobs share identical `ModelPart` geometry and `RenderType`.

### Why That Is Slow
Even with C2-inlined CPU cuboid emitters (`V5-RFC-013`), writing `300,000+` `36 B` vertices per frame saturates CPU memory write bandwidth and stalls the Render thread while the GPU sits ~50% idle.

### How IJWFPS Improves It
Uses RenderPearl `26.4.1`'s native dual-binding `VertexFormat` (`stepRate = 0` static `24 B/vertex` `StaticPartMeshAtlas` + `stepRate = 1` per-instance `64 B` `InstRow0..2`, `Color`, `UV1`, `UV2`, `InstFlags` stream) with `ijwfps:core/entity_instanced.vsh` + verbatim `minecraft:core/entity.fsh`. Coplanar `EQUAL`/`GEQUAL`, blended, translucent, decal, and overlaid entity states automatically stay on the CPU path so zero z-fighting can occur. Guarded by `OnDiskCrashSentinel` and `SwitchPointCircuitBreaker`, with deterministic `GpuBuffer.close()` on reload, level unload, and shutdown.

<details>
<summary><strong>Technical Depth: Code References, Invariants &amp; Parity Guards</strong></summary>

- **Mixins:**
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ModelPartInstancedMeshMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ModelPartInstancedMeshMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ModelFeatureRendererGpuInstancingMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ModelFeatureRendererGpuInstancingMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/RenderTypeFeatureRendererInstancingMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/RenderTypeFeatureRendererInstancingMixin.java)
  - [`src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ShaderManagerEntityInstancingMixin.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/mixin/d6_entities/entity_gpu_instancing/ShaderManagerEntityInstancingMixin.java)
- **Engine, Bridge & Shader:** [`EntityGpuInstancer.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/entity/EntityGpuInstancer.java), [`StaticPartMeshAtlas.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/entity/StaticPartMeshAtlas.java), [`InstancedEntityPipelines.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/engine/entity/InstancedEntityPipelines.java), [`IjwfpsInstancedPartAccess.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/bridge/v5/IjwfpsInstancedPartAccess.java), [`entity_instanced.vsh`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/resources/assets/ijwfps/shaders/core/entity_instanced.vsh).

</details>
