# Feature Index (All 80 Registered Features)

Master catalog of every optimization feature declared in [`FeatureRegistry.java`](https://github.com/hihumanzone/ijwfps/blob/main/src/main/java/com/ijwfps/registry/FeatureRegistry.java) for `IJWFPS 5.0.0` (`80` features owning `188` mixins: `70` common + `118` client). Every Feature ID below is valid in [`custom."ijwfps:overrides"`](Mod-Author-Overrides-API) and links directly to its full explanation.

> **Active count on the 17-companion-mod recommended stack:** `74 / 80` active (`6` vanilla-only fallbacks auto-disabled when `Sodium`, `Iris`, and `Lithium` are present).

---

## D1 — Boot, Classloading, Registries & Assets (`3` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`assets.font_reload_lazy_fix`](Opt-Boot-and-Asset-Reloads#assetsfont_reload_lazy_fix) | `R2` | `RFC-037` | Client | `3` | — | Defers `FontSet.glyphsByWidth` until first `§k` render so `ModernFix` `LazyGlyphProvider` stays lazy, plus static Unihex table |
| [`assets.texture_mipmap_copy_fast`](Opt-Boot-and-Asset-Reloads#assetstexture_mipmap_copy_fast) | `R1` | `RFC-038` | Client | `3` | — | Row-cached `alphaTestCoverage`, flat-queue `TextureUtil.solidify`, and `memCopy` `NativeImage.copyRect` |
| [`boot.parallel_mipmaps_and_atlas_upload`](Opt-Boot-and-Asset-Reloads#bootparallel_mipmaps_and_atlas_upload) | `R3` | `V5-RFC-011` | Client | `2` | — | Work-stealing parallel `SpriteLoader` mipmap generation, background pre-packing, and single-buffer direct atlas upload |

---

## D2 — Client Main Loop, Scheduling & Thread Arbitration (`1` feature)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`threading.core_priority_arbiter`](Opt-Client-Loop-and-Scheduling#threadingcore_priority_arbiter) | `R1` | `V5-RFC-001` | Common + Client | `3` | — | Fixes vanilla `availableProcessors() > 4` guard, sets strict Render > Server > Worker priorities, and applies Windows EcoQoS |

---

## D3 — RenderPearl / Low-Level GPU Backend (`8` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`vulkan.checkpoints`](Opt-RenderPearl-Vulkan-Backend#vulkancheckpoints) | `R2` | — | Client | `1` | — | Strips NVIDIA/AMD diagnostic checkpoint extensions during Vulkan device init |
| [`vulkan.frontend_pass`](Opt-RenderPearl-Vulkan-Backend#vulkanfrontend_pass) | `R2` | — | Client | `1` | — | Deduplicates frontend render pass pipeline/texture binds and eliminates lambda allocations |
| [`vulkan.direct_buffer_mapping`](Opt-RenderPearl-Vulkan-Backend#vulkandirect_buffer_mapping) | `R3` | — | Client | `1` | — | Persistent VMA host-visible mapping and cached `VkBufferView` holders |
| [`vulkan.encoder_state`](Opt-RenderPearl-Vulkan-Backend#vulkanencoder_state) | `R3` | — | Client | `2` | — | Encoder-owned `VkFramebuffer` cache, off-heap descriptor scratch, and texture-view invalidation bus |
| [`vulkan.render_pass`](Opt-RenderPearl-Vulkan-Backend#vulkanrender_pass) | `R3` | — | Client | `1` | `dependsOn`: `vulkan.encoder_state`, `vulkan.direct_buffer_mapping` | Deduplicates redundant Vulkan pipeline, descriptor, buffer, viewport, and scissor bindings |
| [`vulkan.scoped_barriers`](Opt-RenderPearl-Vulkan-Backend#vulkanscoped_barriers) | `R3` | — | Client | `2` | `dependsOn`: `vulkan.encoder_state` | Narrows RenderPearl blanket `ALL_COMMANDS` pipeline barriers to spec-compliant Sync2 scopes |
| [`vulkan.surface_blit`](Opt-RenderPearl-Vulkan-Backend#vulkansurface_blit) | `R3` | — | Client | `4` | — | Single-command-buffer swapchain blit with encoder-owned synchronization scratch structs |
| [`vulkan.vanilla_chunk_gpu_data`](Opt-RenderPearl-Vulkan-Backend#vulkanvanilla_chunk_gpu_data) | `R2` | — | Client | `3` | `conflictsWith`: `sodium` | Fast native writes for vanilla chunk section/indexed draw GPU data and FastUtil `UberGpuBuffer` map |

---

## D4 — Core Rendering Pipeline, FrameGraph & Staging (`10` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`render.direct_buffer_access`](Opt-Core-Rendering-and-Staging#renderdirect_buffer_access) | `R2` | — | Client | `4` | — | Exposes direct raw batch reservation on plain `BufferBuilder` instances and read-only render bridges |
| [`render.byte_buffer_access`](Opt-Core-Rendering-and-Staging#renderbyte_buffer_access) | `R2` | — | Client | `2` | — | Exposes validated native pointer and size directly from `ByteBufferBuilder.Result` |
| [`render.staged_vertex_upload`](Opt-Core-Rendering-and-Staging#renderstaged_vertex_upload) | `R3` | — | Client | `1` | `dependsOn`: `render.byte_buffer_access`, `vulkan.direct_buffer_mapping` | Direct persistent staging `memCopy` and coalesced dual buffer-copy barrier in `StagedVertexBuffer` |
| [`render.staged_direct_write`](Opt-Core-Rendering-and-Staging#renderstaged_direct_write) | `R4` | `RFC-040` | Client | `3` | `dependsOn`: `render.staged_vertex_upload`, `vulkan.direct_buffer_mapping` | Zero-copy direct vertex writes into `HOST_CACHED` Vulkan staging buffers with pool hysteresis and runtime circuit breaker |
| [`render.frame_arena`](Opt-Core-Rendering-and-Staging#renderframe_arena) | `R2` | — | Client | `2` | — | Bounded Render-thread frame arena for `PoseStack.Pose` and `Matrix4f` snapshots in `SubmitNodeCollection` |
| [`render.feature_group_prepare`](Opt-Core-Rendering-and-Staging#renderfeature_group_prepare) | `R1` | — | Client | `1` | — | Fixes `O(N^2)` index count loop and single-item iterator allocation in `RenderTypeFeatureRenderer` |
| [`render.weather_column_cache`](Opt-Core-Rendering-and-Staging#renderweather_column_cache) | `R2` | `RFC-005` | Client | `2` | `dependsOn`: `render.direct_buffer_access`, `particle.light_cache` | L1-resident weather column grid cache, zero-alloc frustum test, and persistent staging buffer |
| [`render.vanilla_chunk_draw`](Opt-Core-Rendering-and-Staging#rendervanilla_chunk_draw) | `R2` | — | Client | `2` | `conflictsWith`: `sodium` | Array-indexed chunk layer buffers and zero-alloc draw group assembly (Vanilla without Sodium) |
| [`render.vanilla_vertex_math`](Opt-Core-Rendering-and-Staging#rendervanilla_vertex_math) | `R2` | — | Client | `3` | `conflictsWith`: `sodium` | Zero-alloc `VertexConsumer` default matrix transforms and `putBakedQuad` (Vanilla without Sodium) |
| [`render.vanilla_buffer_builder`](Opt-Core-Rendering-and-Staging#rendervanilla_buffer_builder) | `R2` | — | Client | `1` | `conflictsWith`: `sodium`, `iris` | Inlinable fast path and batch writer for vanilla `BufferBuilder` |

---

## D5 — Terrain Meshing, Culling & Chunk Rendering (`12` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`compat.sodium.block_renderer_lambdas`](Opt-Terrain-Meshing-and-Culling#compatsodiumblock_renderer_lambdas) | `R2` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) | Caches capturing `Predicate`/`Bufferer` lambdas in Sodium `BlockRenderer.renderModel` |
| [`compat.sodium.cloned_chunk_section`](Opt-Terrain-Meshing-and-Culling#compatsodiumcloned_chunk_section) | `R2` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `world.paletted_container` | Lightweight uniform container fast path for Sodium `ClonedChunkSection` |
| [`compat.sodium.level_slice`](Opt-Terrain-Meshing-and-Culling#compatsodiumlevel_slice) | `R2` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `world.paletted_container` | Skips redundant `4,096`-element unpacks on uniform sections inside Sodium `LevelSlice` |
| [`compat.sodium.biome_color_slice`](Opt-Terrain-Meshing-and-Culling#compatsodiumbiome_color_slice) | `R2` | — | Client | `3` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `world.paletted_container` | Uniform-biome plane reuse in Sodium `LevelBiomeSlice` and `LevelColorCache` |
| [`compat.moreculling.fast_shape_cache`](Opt-Terrain-Meshing-and-Culling#compatmorecullingfast_shape_cache) | `R2` | — | Client | `2` | `requires`: `moreculling` (`>=1.10.0-alpha.1 <2.0.0`), `sodium` (`>=0.9.0 <0.10.0`) | Zero-alloc shape-pair cache and unified occlusion path for MoreCulling + Sodium |
| [`meshing.blockstate_dispatch_cache`](Opt-Terrain-Meshing-and-Culling#meshingblockstate_dispatch_cache) | `R2` | `RFC-017` | Common | `3` | — | Post-mixin `ClassValue` override flags on `Block` + reload-safe tag epoch eliminating megamorphic dispatch |
| [`compat.moreculling.dispatch_cache`](Opt-Terrain-Meshing-and-Culling#compatmorecullingdispatch_cache) | `R2` | `RFC-017` | Client | `1` | `requires`: `moreculling` (`>=1.10.0-alpha.1 <2.0.0`) · `dependsOn`: `meshing.blockstate_dispatch_cache` | Guards MoreCulling's `usesCustomShouldDrawFace` dispatch behind `BlockDispatchCache` bitflags |
| [`world.paletted_subbox_word_unpack`](Opt-Terrain-Meshing-and-Culling#worldpaletted_subbox_word_unpack) | `R2` | `RFC-018` | Common | `4` | `dependsOn`: `world.paletted_container` | Shift-based contiguous row word unpacker and direct array palette lookup in `PalettedContainer` |
| [`compat.lithium.palette_array_access`](Opt-Terrain-Meshing-and-Culling#compatlithiumpalette_array_access) | `R2` | `RFC-018` | Common | `1` | `requires`: `lithium` (`>=0.27.0 <0.28.0`) · `dependsOn`: `world.paletted_subbox_word_unpack` | Exposes `LithiumHashPalette.entries` array for zero-virtual-dispatch sub-box unpacking |
| [`compat.sodium.quad_metadata_fast`](Opt-Terrain-Meshing-and-Culling#compatsodiumquad_metadata_fast) | `R3` | `RFC-019` | Client | `2` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) | Pointer-identity fast paths for Sodium `setItemRenderType` and `SodiumQuadAtlas.of`, plus raw `NormI8` copy |
| [`compat.sodium.directional_visgraph`](Opt-Terrain-Meshing-and-Culling#compatsodiumdirectional_visgraph) | `R3` | `RFC-020` | Client | `2` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) | Zero-alloc worker-local scratch and fixed early-exit face loop for Sodium `DirectionalVisGraph` |
| [`threading.sodium_worker_arbiter`](Opt-Terrain-Meshing-and-Culling#threadingsodium_worker_arbiter) | `R1` | `V5-RFC-001` | Client | `3` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `threading.core_priority_arbiter` | Lowers Sodium `ChunkBuilder` workers to `MIN_PRIORITY` + EcoQoS while holding Async Cull above workers |

---

## D6 — Entities, Block Entities & Particles (`16` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`particle.light_cache`](Opt-Entities-and-Particles#particlelight_cache) | `R2` | — | Client | `3` | — | Epoch-invalidated per-particle block light coordinate cache avoiding `BlockPos` allocations |
| [`particle.single_quad_fast`](Opt-Entities-and-Particles#particlesingle_quad_fast) | `R1` | — | Client | `1` | — | Eliminates per-particle `Quaternionf` heap allocation in `SingleQuadParticle.extract` |
| [`entity.vanilla_model_part_compile`](Opt-Entities-and-Particles#entityvanilla_model_part_compile) | `R2` | — | Client | `1` | `conflictsWith`: `sodium`, `iris` · `dependsOn`: `render.vanilla_buffer_builder`, `render.vanilla_vertex_math` | Zero-alloc hoisted matrix compilation for vanilla `ModelPart.Cube` |
| [`compat.sodium.entity_batch`](Opt-Entities-and-Particles#compatsodiumentity_batch) | `R2` | — | Client | `3` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `render.direct_buffer_access` | Direct `BufferBuilder` batch writes for Sodium `EntityRenderer` and `ModelPart` compilation |
| [`compat.sodium.baked_model_encoder`](Opt-Entities-and-Particles#compatsodiumbaked_model_encoder) | `R2` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `render.direct_buffer_access` | Direct `BufferBuilder` quad writes bypassing `MemoryStack` in Sodium `BakedModelEncoder` |
| [`compat.sodium.quad_particle_batch`](Opt-Entities-and-Particles#compatsodiumquad_particle_batch) | `R2` | `RFC-006` | Client | `1` | `dependsOn`: `render.direct_buffer_access` | Single-reserve batched `QuadParticleRenderState.buildLayer` with quaternion basis cache |
| [`threading.entityculling_arbiter`](Opt-Entities-and-Particles#threadingentityculling_arbiter) | `R2` | `V5-RFC-002` | Client | `2` | `requires`: `entityculling` (`>=1.12.0 <2.0.0`) · `dependsOn`: `threading.core_priority_arbiter` | Lowers `EntityCulling` `CullThread` priority + EcoQoS and paces stationary camera/chunk scans on `<= 6` cores |
| [`particle.air_collision_fast_path`](Opt-Entities-and-Particles#particleair_collision_fast_path) | `R2` | `RFC-008` | Client | `1` | — | Sound empty-section/air collision fast path and lazy `AABB` materialization in `Particle.move` |
| [`compat.sodium.vertex_serializer_cache`](Opt-Entities-and-Particles#compatsodiumvertex_serializer_cache) | `R1` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) | Lock-free 16-slot direct-mapped identity cache ahead of Sodium `VertexSerializerRegistryImpl` |
| [`entity.renderer_lazy_cache`](Opt-Entities-and-Particles#entityrenderer_lazy_cache) | `R1` | `RFC-009` | Client | `2` | — | Lazy reload-invalidated `EntityType -> EntityRenderer` field cache restoring `O(1)` lookup |
| [`entity.shared_flags_mirror`](Opt-Entities-and-Particles#entityshared_flags_mirror) | `R1` | `RFC-012` | Common + Client | `4` | — | Primitive shared-flags mirror on `Entity`, fast `LivingEntity.isCurrentlyGlowing`, and `cos` reuse in `HumanoidModel` |
| [`compat.sodium.matrix_rotate_zyx`](Opt-Entities-and-Particles#compatsodiummatrix_rotate_zyx) | `R2` | `RFC-013` | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) | Single-pass zero-axis-specialized ZYX rotation for `PoseStack.Pose` in Sodium `MatrixHelper.rotateZYX` |
| [`compat.fabric.block_model_fast_path`](Opt-Entities-and-Particles#compatfabricblock_model_fast_path) | `R3` | `RFC-014` | Client | `4` | `requires`: `fabric-renderer-api-v1` (`>=18.0.0 <19.0.0`) | Pure-vanilla `BlockStateModel` fast path bypassing per-frame FRAPI `MutableMeshImpl` allocation |
| [`compat.sodium.multi_quad_batch`](Opt-Entities-and-Particles#compatsodiummulti_quad_batch) | `R3` | `RFC-015` | Client | `3` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `render.direct_buffer_access`, `compat.sodium.baked_model_encoder` | 3-axis cardinal normal reuse and hoisted-matrix multi-quad direct emission for entities, items, and block models |
| [`render.entity_pose_and_normal_fastpath`](Opt-Entities-and-Particles#renderentity_pose_and_normal_fastpath) | `R3` | `V5-RFC-013` | Client | `4` | — | Direct trusted normal solver, C2-inlined cuboid emitter, per-frame sprite-active dedup, 2-axis `Z=0` rotation, item AABB cache, and consecutive `VertexConsumer` reuse |
| [`render.entity_gpu_part_instancing`](Opt-Entities-and-Particles#renderentity_gpu_part_instancing) | `R5` | `V5-RFC-015` | Client | `4` | Vulkan-only; yields to Iris shaders, custom entity core shaders, and OpenGL | Hardware-instanced `ModelPart` rendering using RenderPearl dual-binding `VertexFormat` (`24 B` static part atlas + `64 B/instance` transforms) with `OnDiskCrashSentinel` and `SwitchPoint` breaker |

---

## D7 — UI, HUD, Text & Fonts (`8` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`ui.gui_renderer_cache`](Opt-UI-HUD-Text-and-Fonts#uigui_renderer_cache) | `R2` | — | Client | `1` | — | Caches compiled pipeline lookups and `GpuBuffer` slices across `GuiRenderer` batches |
| [`compat.sodium.baked_glyph_fast`](Opt-UI-HUD-Text-and-Fonts#compatsodiumbaked_glyph_fast) | `R2` | — | Client | `1` | `requires`: `sodium` (`>=0.9.0 <0.10.0`) · `dependsOn`: `render.direct_buffer_access` | Eliminates `CallbackInfo` allocation and writes glyphs directly to `BufferBuilder` with Sodium |
| [`ui.font_ascii_cache`](Opt-UI-HUD-Text-and-Fonts#uifont_ascii_cache) | `R1` | `RFC-001` | Client | `3` | — | Direct 256-entry ASCII glyph cache on `FontSet.Source` and identity fast path on `CachedFontProvider` |
| [`ui.glyph_pose_scratch`](Opt-UI-HUD-Text-and-Fonts#uiglyph_pose_scratch) | `R1` | `RFC-002` | Client | `4` | `dependsOn`: `render.direct_buffer_access` | Zero-alloc 2D `Matrix3x2fc` GUI glyph/effect rendering and reusable `GuiRenderer` glyph visitor |
| [`ui.text_outline_single_pass`](Opt-UI-HUD-Text-and-Fonts#uitext_outline_single_pass) | `R2` | `RFC-003` | Client | `4` | `dependsOn`: `render.direct_buffer_access` | Single-pass direct text & 8×-outline emission in `TextFeatureRenderer` and zero-`Style.withColor` outline prep |
| [`ui.item_render_state_pool`](Opt-UI-HUD-Text-and-Fonts#uiitem_render_state_pool) | `R2` | `RFC-004` | Client | `4` | `dependsOn`: `render.frame_arena` | Pools `TrackingItemStackRenderState` in `IjwfpsRenderFrameArena` with copy-key-on-miss atlas protection |
| [`render.text_pass_uninterleave`](Opt-UI-HUD-Text-and-Fonts#rendertext_pass_uninterleave) | `R2` | `V5-RFC-007` | Client | `3` | `dependsOn`: `ui.text_outline_single_pass` | Two-pass glowing text un-interleaving (`NORMAL` then `POLYGON_OFFSET`) keeping `RFC-040` zero-copy active |
| [`render.retained_sign_text_geometry`](Opt-UI-HUD-Text-and-Fonts#renderretained_sign_text_geometry) | `R4` | `V5-RFC-008` | Client | `3` | `dependsOn`: `ui.text_outline_single_pass` | Local-space retained glyph-quad cache with 2-hit pose-slab copy and strict font/atlas/level invalidation |

---

## D9 & D10 — Server Tick, World Mechanics, AI & Lighting (`10` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`server.chunk_cache_spatial`](Opt-Server-World-AI-and-Lighting#serverchunk_cache_spatial) | `R2` | `RFC-030` | Common | `2` | — | Zero-alloc 8×8 direct-mapped spatial FULL-chunk cache on `ServerLevel.getChunk` |
| [`world.paletted_container`](Opt-Server-World-AI-and-Lighting#worldpaletted_container) | `R2` | — | Common | `1` | — | Specialized shift-indexed `PalettedContainer.get` and bulk sub-box unpacking |
| [`world.simple_bit_storage`](Opt-Server-World-AI-and-Lighting#worldsimple_bit_storage) | `R1` | — | Common | `1` | `conflictsWith`: `lithium` | Removes `Long` varargs autoboxing in `SimpleBitStorage` bounds checks (Vanilla without Lithium) |
| [`world.entity_fluid_interaction`](Opt-Server-World-AI-and-Lighting#worldentity_fluid_interaction) | `R1` | — | Common | `1` | — | Eliminates `ArrayList` iterator allocations for dry entities in `EntityFluidInteraction` |
| [`ai.nearest_item_min_scan`](Opt-Server-World-AI-and-Lighting#ainearest_item_min_scan) | `R1` | `RFC-022` | Common | `1` | — | Replaces `O(N log N)` TimSort + Stream in `NearestItemSensor.doTick` with tie-exact `O(N)` min scan |
| [`world.entity_block_effects_fast`](Opt-Server-World-AI-and-Lighting#worldentity_block_effects_fast) | `R1` | `RFC-024` | Common | `2` | — | Guards empty `StepBasedCollector` flushes, reorders `isOnFire()`, and reuses reentrancy-safe `BlockStepVisitor` |
| [`ai.pathfinder_zero_alloc`](Opt-Server-World-AI-and-Lighting#aipathfinder_zero_alloc) | `R2` | `RFC-025` | Common | `2` | — | Zero-alloc `BlockPos` reuse, 32-bit `PathType` bitmask, lambda-free cache, and linear path reconstruction |
| [`ai.nearest_living_and_brain`](Opt-Server-World-AI-and-Lighting#ainearest_living_and_brain) | `R2` | `RFC-026` | Common | `4` | — | Stable Schwartzian sort in `NearestLivingEntitySensor`, lazy line-of-sight cache, zero-`Optional` `Brain` checks |
| [`lighting.propagation_fast_path`](Opt-Server-World-AI-and-Lighting#lightingpropagation_fast_path) | `R2` | `RFC-028` | Common | `5` | — | Inline scalar MRU in `DataLayerStorageMap`, COW-safe writable/affected caches, and interior `1..14` hoisting |
| [`light.incremental_paged_storage`](Opt-Server-World-AI-and-Lighting#lightincremental_paged_storage) | `R3` | `V5-RFC-003` | Common | `3` | `dependsOn`: `lighting.propagation_fast_path` | `O(Delta)` Copy-on-Write `4×4×4` paged light section storage eliminating full map clones on `swapSectionMap()` |

---

## D11 — Worldgen, Noise & Biomes (`9` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`worldgen.perlin_noise`](Opt-Worldgen-Noise-and-Biomes#worldgenperlin_noise) | `R2` | — | Common | `3` | — | Y/Z table hoisting and flattened gradient LUTs for `PerlinNoise` and `SmearedPerlinNoise` |
| [`worldgen.vertical_gradient`](Opt-Worldgen-Noise-and-Biomes#worldgenvertical_gradient) | `R1` | — | Common | `2` | — | Allocation-free positional `Xoroshiro128++` evaluation in `VerticalGradientCondition` |
| [`worldgen.ore_feature`](Opt-Worldgen-Noise-and-Biomes#worldgenore_feature) | `R2` | — | Common | `1` | — | Thread-local scratch arrays eliminating per-vein `double[]`/`int[]` allocations in `OreFeature` |
| [`worldgen.biome_resolver`](Opt-Worldgen-Noise-and-Biomes#worldgenbiome_resolver) | `R2` | — | Common | `1` | — | Eliminates `ObjectArraySet` allocations per section in `CachedChunkBiomeResolver` |
| [`worldgen.climate_rtree`](Opt-Worldgen-Noise-and-Biomes#worldgenclimate_rtree) | `R1` | — | Common | `1` | — | Eliminates per-query `long[7]` allocation in `Climate.RTree.search` |
| [`worldgen.aquifer_column_cache`](Opt-Worldgen-Noise-and-Biomes#worldgenaquifer_column_cache) | `R2` | `RFC-033` | Common | `1` | — | 12-cell horizontal aquifer column cache, reused `MutableDouble`, and primitive `surfaceLevelCache` |
| [`worldgen.ore_vein_and_density_pool`](Opt-Worldgen-Noise-and-Biomes#worldgenore_vein_and_density_pool) | `R2` | `RFC-034` | Common | `4` | — | Lazy `OreVeinRule` richness prefill with empty-chunk short-circuit and bounded worker `DensityBuffer` pool |
| [`worldgen.biome_and_rtree_soa`](Opt-Worldgen-Noise-and-Biomes#worldgenbiome_and_rtree_soa) | `R2` | `RFC-035` | Common | `8` | `dependsOn`: `worldgen.biome_resolver`, `worldgen.climate_rtree` | Contiguous SoA `Climate.RTree` search with early-exit, zero-`TargetPoint` lookup, and bitmask `getFiddle` |
| [`worldgen.terrain_material_rules`](Opt-Worldgen-Noise-and-Biomes#worldgenterrain_material_rules) | `R3` | `RFC-036` | Common | `6` | — | Primitive `LazyY`/`LazyXZ` fields, flat `SequenceRule` & fused `Condition+BlockRule`, section-hoisted `fillColumn` |

---

## D12 — Networking, Serialization, NBT & Disk I/O (`3` features)

| Feature ID | Risk | RFC | Env | Mixins | Conditions / Dependencies | Summary |
|---|---|---|---|---:|---|---|
| [`compat.lithium.compound_tag_small_map`](Opt-Serialization-NBT-and-IO#compatlithiumcompound_tag_small_map) | `R2` | — | Common | `2` | `requires`: `lithium` (`>=0.27.0 <0.28.0`) | Replaces Lithium's eager 32-slot `CompoundTag` map with lazy 4-entry inline `IjwfpsSmallTagMap` (`32 B`) |
| [`io.chunk_serialize_direct_nbt`](Opt-Serialization-NBT-and-IO#iochunk_serialize_direct_nbt) | `R2` | `RFC-031` | Common | `1` | — | Direct NBT section serializer with external ID-indexed immutable `BlockState`/`Biome` tag caches bypassing DFU |
| [`net.singleplayer_chunk_loopback`](Opt-Serialization-NBT-and-IO#netsingleplayer_chunk_loopback) | `R3` | `V5-RFC-012` | Common + Client | `6` | `LocalChannel` singleplayer only | Zero-wire singleplayer chunk & light loopback via immutable section snapshots and in-place client apply |
