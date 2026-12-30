package com.ijwfps.registry;

import java.util.List;

/**
 * Single source of truth declaring every IJWFPS optimization feature, its domain, risk band,
 * owned mixins, dependency DAG edges, companion-mod version bounds, and conflicts.
 */
public final class FeatureRegistry {
    public static final String SODIUM_VERIFIED_RANGE = ">=0.9.0 <0.10.0";
    public static final String MORECULLING_VERIFIED_RANGE = ">=1.10.0-alpha.1 <2.0.0";
    public static final String LITHIUM_VERIFIED_RANGE = ">=0.27.0 <0.28.0";
    public static final String MODERNFIX_VERIFIED_RANGE = ">=5.27.0 <6.0.0";
    public static final String FRAPI_VERIFIED_RANGE = ">=18.0.0 <19.0.0";
    public static final String ENTITYCULLING_VERIFIED_RANGE = ">=1.12.0 <2.0.0";

    private static final List<FeatureDef> FEATURES = List.of(
            // =========================================================================
            // D1: Boot, Classloading, Registries & Assets
            // =========================================================================
            FeatureDef.builder("assets.font_reload_lazy_fix", Domain.D1_BOOT_ASSETS, RiskBand.R2)
                    .rfc("RFC-037")
                    .mixins(
                            "d1_boot.font_reload_lazy_fix.FontManagerFinalizeFastMixin",
                            "d1_boot.font_reload_lazy_fix.FontSetSelectFastMixin",
                            "d1_boot.font_reload_lazy_fix.UnihexGlyphInfoFastMixin")
                    .summary(
                            "Skips redundant 65K warm-up and defers FontSet.glyphsByWidth until first §k obfuscated render so ModernFix LazyGlyphProvider stays truly lazy across reload prepare/apply, plus static Unihex GlyphInfo[33] table (RFC-037).")
                    .build(),
            FeatureDef.builder("assets.texture_mipmap_copy_fast", Domain.D1_BOOT_ASSETS, RiskBand.R1)
                    .rfc("RFC-038")
                    .mixins(
                            "d1_boot.texture_mipmap_copy_fast.MipmapGeneratorFastMixin",
                            "d1_boot.texture_mipmap_copy_fast.TextureUtilSolidifyFastMixin",
                            "d1_boot.texture_mipmap_copy_fast.NativeImageCopyRectFastMixin")
                    .summary(
                            "Row-cached alphaTestCoverage cell early-exit, flat-queue direct-RGBA TextureUtil.solidify, and memCopy NativeImage.copyRect (RFC-038).")
                    .build(),
            FeatureDef.builder("boot.parallel_mipmaps_and_atlas_upload", Domain.D1_BOOT_ASSETS, RiskBand.R3)
                    .rfc("V5-RFC-011")
                    .mixins(
                            "d1_boot.parallel_atlas.SpriteLoaderParallelMipmapMixin",
                            "d1_boot.parallel_atlas.TextureAtlasDirectUploadMixin")
                    .summary(
                            "Work-stealing parallel SpriteLoader mipmap generation, background-thread parallel static-sprite pre-packing, and single-buffer direct TextureAtlas initial upload (V5-RFC-011).")
                    .build(),

            // =========================================================================
            // D2: Client Main Loop, Scheduling & Thread Arbitration
            // =========================================================================
            FeatureDef.builder("threading.core_priority_arbiter", Domain.D2_CLIENT_LOOP, RiskBand.R1)
                    .rfc("V5-RFC-001")
                    .mixins(
                            "d2_loop.core_priority_arbiter.MinecraftPriorityMixin",
                            "d2_loop.core_priority_arbiter.MinecraftServerPriorityMixin",
                            "d2_loop.core_priority_arbiter.UtilExecutorPriorityMixin")
                    .summary(
                            "Fixes vanilla's availableProcessors() > 4 priority guard, sets strict Render > Server > Worker priorities on constrained CPUs, and applies Windows ThreadPowerThrottling QoS (V5-RFC-001).")
                    .build(),

            // =========================================================================
            // D3: RenderPearl / Low-Level GPU Backend (Vulkan & D3D12)
            // =========================================================================
            FeatureDef.builder("vulkan.checkpoints", Domain.D3_VULKAN_BACKEND, RiskBand.R2)
                    .mixins("d3_vulkan.checkpoints.VulkanBackendCheckpointMixin")
                    .summary("Strips NVIDIA/AMD diagnostic checkpoint extensions during Vulkan device init.")
                    .build(),
            FeatureDef.builder("vulkan.frontend_pass", Domain.D3_VULKAN_BACKEND, RiskBand.R2)
                    .mixins("d3_vulkan.frontend_pass.FrontendRenderPassMixin")
                    .summary(
                            "Deduplicates frontend render pass pipeline/texture binds and eliminates lambda allocations.")
                    .build(),
            FeatureDef.builder("vulkan.direct_buffer_mapping", Domain.D3_VULKAN_BACKEND, RiskBand.R3)
                    .mixins("d3_vulkan.direct_buffer_mapping.VulkanGpuBufferDirectMixin")
                    .summary("Persistent VMA host-visible mapping and cached VkBufferView holders.")
                    .build(),
            FeatureDef.builder("vulkan.encoder_state", Domain.D3_VULKAN_BACKEND, RiskBand.R3)
                    .mixins(
                            "d3_vulkan.encoder_state.VulkanCommandEncoderMixin",
                            "d3_vulkan.encoder_state.VulkanGpuTextureViewMixin")
                    .summary(
                            "Encoder-owned VkFramebuffer cache, off-heap descriptor scratch, and texture-view invalidation bus.")
                    .build(),
            FeatureDef.builder("vulkan.render_pass", Domain.D3_VULKAN_BACKEND, RiskBand.R3)
                    .mixins("d3_vulkan.render_pass.VulkanRenderPassMixin")
                    .dependsOn("vulkan.encoder_state", "vulkan.direct_buffer_mapping")
                    .summary(
                            "Deduplicates redundant Vulkan pipeline, descriptor, buffer, viewport, and scissor bindings.")
                    .build(),
            FeatureDef.builder("vulkan.scoped_barriers", Domain.D3_VULKAN_BACKEND, RiskBand.R3)
                    .mixins(
                            "d3_vulkan.scoped_barriers.VulkanCommandEncoderBarrierMixin",
                            "d3_vulkan.scoped_barriers.VulkanTransientMemoryMixin")
                    .dependsOn("vulkan.encoder_state")
                    .summary(
                            "Narrows RenderPearl blanket ALL_COMMANDS pipeline barriers to spec-compliant Sync2 scopes.")
                    .build(),
            FeatureDef.builder("vulkan.surface_blit", Domain.D3_VULKAN_BACKEND, RiskBand.R3)
                    .mixins(
                            "d3_vulkan.surface_blit.VulkanCommandEncoderBlitMixin",
                            "d3_vulkan.surface_blit.VulkanQueueSubmissionMixin",
                            "d3_vulkan.surface_blit.VulkanGpuSurfaceBlitMixin",
                            "d3_vulkan.surface_blit.D3D12GpuSurfaceBlitMixin")
                    .summary("Single-command-buffer swapchain blit with encoder-owned synchronization scratch structs.")
                    .build(),
            FeatureDef.builder("vulkan.vanilla_chunk_gpu_data", Domain.D3_VULKAN_BACKEND, RiskBand.R2)
                    .mixins(
                            "d3_vulkan.vanilla_chunk_gpu_data.ChunkSectionInfoFastWriteMixin",
                            "d3_vulkan.vanilla_chunk_gpu_data.IndexedDrawFastWriteMixin",
                            "d3_vulkan.vanilla_chunk_gpu_data.UberGpuBufferMixin")
                    .conflictsWith("sodium")
                    .summary(
                            "Fast native writes for vanilla chunk section/indexed draw GPU data and FastUtil UberGpuBuffer map.")
                    .build(),

            // =========================================================================
            // D4: Core Rendering Pipeline, FrameGraph & Staging
            // =========================================================================
            FeatureDef.builder("render.direct_buffer_access", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.direct_buffer_access.BufferBuilderDirectAccessMixin",
                            "d4_render.direct_buffer_access.BakedSheetGlyphAccessMixin",
                            "d4_render.direct_buffer_access.FrustumFastAccessMixin",
                            "d4_render.direct_buffer_access.QuadParticleStorageAccessMixin")
                    .summary(
                            "Exposes direct raw batch reservation on plain BufferBuilder instances and pure read-only render bridges.")
                    .build(),
            FeatureDef.builder("render.byte_buffer_access", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.byte_buffer_access.ByteBufferBuilderFastReserveMixin",
                            "d4_render.byte_buffer_access.ByteBufferBuilderResultMixin")
                    .summary("Exposes validated native pointer and size directly from ByteBufferBuilder.Result.")
                    .build(),
            FeatureDef.builder("render.staged_vertex_upload", Domain.D4_RENDER_PIPELINE, RiskBand.R3)
                    .mixins("d4_render.staged_vertex_upload.StagedVertexBufferUploadMixin")
                    .dependsOn("render.byte_buffer_access", "vulkan.direct_buffer_mapping")
                    .summary(
                            "Direct persistent staging memCopy and coalesced dual buffer-copy barrier in StagedVertexBuffer.")
                    .build(),
            FeatureDef.builder("render.staged_direct_write", Domain.D4_RENDER_PIPELINE, RiskBand.R4)
                    .rfc("RFC-040")
                    .mixins(
                            "d4_render.staged_direct_write.ByteBufferBuilderDirectWriteMixin",
                            "d4_render.staged_direct_write.StagedVertexBufferPoolHysteresisMixin",
                            "d4_render.staged_direct_write.StagedVertexBufferDirectWriteMixin")
                    .dependsOn("render.staged_vertex_upload", "vulkan.direct_buffer_mapping")
                    .summary(
                            "Zero-copy direct vertex writes into HOST_CACHED coherent Vulkan staging buffers with 2-frame pool hysteresis and runtime circuit-breaker fallback (RFC-040).")
                    .build(),
            FeatureDef.builder("render.frame_arena", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.frame_arena.MinecraftRenderFrameArenaMixin",
                            "d4_render.frame_arena.SubmitNodeCollectionFastMixin")
                    .summary(
                            "Bounded Render-thread frame arena for PoseStack.Pose and Matrix4f snapshots in SubmitNodeCollection.")
                    .build(),
            FeatureDef.builder("render.feature_group_prepare", Domain.D4_RENDER_PIPELINE, RiskBand.R1)
                    .mixins("d4_render.feature_group_prepare.RenderTypeFeatureRendererMixin")
                    .summary(
                            "Fixes O(N^2) index count loop and single-item iterator allocation in RenderTypeFeatureRenderer.")
                    .build(),
            FeatureDef.builder("render.weather_column_cache", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.weather_column_cache.WeatherEffectRendererCacheMixin",
                            "d4_render.weather_column_cache.WeatherRenderStateFastMixin")
                    .dependsOn("render.direct_buffer_access", "particle.light_cache")
                    .summary(
                            "L1-resident weather column grid cache, zero-alloc MoreCulling frustum test, and persistent staging buffer (RFC-005).")
                    .build(),
            FeatureDef.builder("render.vanilla_chunk_draw", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.vanilla_chunk_draw.SectionRenderDispatcherMixin",
                            "d4_render.vanilla_chunk_draw.LevelRendererChunkDrawMixin")
                    .conflictsWith("sodium")
                    .summary(
                            "Array-indexed chunk layer buffers and zero-alloc draw group assembly (Vanilla without Sodium).")
                    .build(),
            FeatureDef.builder("render.vanilla_vertex_math", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins(
                            "d4_render.vanilla_vertex_math.PoseStackPoseAccessor",
                            "d4_render.vanilla_vertex_math.VertexConsumerMatrixFastMixin",
                            "d4_render.vanilla_vertex_math.VertexConsumerPutBakedQuadMixin")
                    .conflictsWith("sodium")
                    .summary(
                            "Zero-alloc VertexConsumer default matrix transforms and putBakedQuad (Vanilla without Sodium).")
                    .build(),
            FeatureDef.builder("render.vanilla_buffer_builder", Domain.D4_RENDER_PIPELINE, RiskBand.R2)
                    .mixins("d4_render.vanilla_buffer_builder.BufferBuilderFastMixin")
                    .conflictsWith("sodium", "iris")
                    .summary("Inlinable fast path and batch writer for vanilla BufferBuilder.")
                    .build(),

            // =========================================================================
            // D5: Terrain Meshing, Culling & Chunk Rendering (Sodium / MoreCulling Interop)
            // =========================================================================
            FeatureDef.builder("compat.sodium.block_renderer_lambdas", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins("d5_meshing.sodium_block_renderer_lambdas.SodiumBlockRendererLambdaMixin")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Caches capturing Predicate/Bufferer lambdas in Sodium BlockRenderer.renderModel.")
                    .build(),
            FeatureDef.builder("compat.sodium.cloned_chunk_section", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins("d5_meshing.sodium_cloned_chunk_section.SodiumClonedChunkSectionMixin")
                    .dependsOn("world.paletted_container")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Lightweight uniform container fast path for Sodium ClonedChunkSection.")
                    .build(),
            FeatureDef.builder("compat.sodium.level_slice", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins("d5_meshing.sodium_level_slice.SodiumLevelSliceMixin")
                    .dependsOn("world.paletted_container")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Skips redundant 4,096-element unpacks on uniform sections inside Sodium LevelSlice.")
                    .build(),
            FeatureDef.builder("compat.sodium.biome_color_slice", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins(
                            "d5_meshing.sodium_biome_color_slice.SodiumLevelBiomeSliceMixin",
                            "d5_meshing.sodium_biome_color_slice.SodiumLevelColorCacheMixin",
                            "d5_meshing.sodium_biome_color_slice.SodiumLevelColorCacheSliceMixin")
                    .dependsOn("world.paletted_container")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Uniform-biome plane reuse in Sodium LevelBiomeSlice and LevelColorCache.")
                    .build(),
            FeatureDef.builder("compat.moreculling.fast_shape_cache", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins(
                            "d5_meshing.moreculling_fast_shape_cache.MoreCullingFastMixin",
                            "d5_meshing.moreculling_fast_shape_cache.MoreCullingBlockContextMixin")
                    .requiresMods("moreculling", "sodium")
                    .supportedModRange("moreculling", MORECULLING_VERIFIED_RANGE)
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Zero-alloc shape-pair cache and unified occlusion path for MoreCulling + Sodium.")
                    .build(),
            FeatureDef.builder("meshing.blockstate_dispatch_cache", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins(
                            "d5_meshing.blockstate_dispatch_cache.BlockDispatchFlagsMixin",
                            "d5_meshing.blockstate_dispatch_cache.HolderReferenceTagEpochMixin",
                            "d5_meshing.blockstate_dispatch_cache.BlockStateBaseDispatchFastMixin")
                    .summary(
                            "Post-mixin ClassValue override flags on Block + reload-safe tag epoch eliminating megamorphic skipRendering/getRenderShape/getShadeBrightness dispatch (RFC-017).")
                    .build(),
            FeatureDef.builder("compat.moreculling.dispatch_cache", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins("d5_meshing.blockstate_dispatch_cache.MoreCullingDispatchFastMixin")
                    .dependsOn("meshing.blockstate_dispatch_cache")
                    .requiresMods("moreculling")
                    .supportedModRange("moreculling", MORECULLING_VERIFIED_RANGE)
                    .summary(
                            "Guards MoreCulling's usesCustomShouldDrawFace dispatch behind BlockDispatchCache bitflags (RFC-017).")
                    .build(),
            FeatureDef.builder("world.paletted_subbox_word_unpack", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins(
                            "d5_meshing.paletted_subbox_word_unpack.SimpleBitStorageRawAccessMixin",
                            "d5_meshing.paletted_subbox_word_unpack.LinearPaletteArrayAccessMixin",
                            "d5_meshing.paletted_subbox_word_unpack.CrudeBiMapArrayAccessMixin",
                            "d5_meshing.paletted_subbox_word_unpack.HashMapPaletteArrayAccessMixin")
                    .dependsOn("world.paletted_container")
                    .summary(
                            "Shift-based contiguous row word unpacker and direct array palette lookup in PalettedContainer.ijwfps$unpackSubBox (RFC-018).")
                    .build(),
            FeatureDef.builder("compat.lithium.palette_array_access", Domain.D5_MESHING_CULLING, RiskBand.R2)
                    .mixins("d5_meshing.paletted_subbox_word_unpack.LithiumHashPaletteArrayAccessMixin")
                    .dependsOn("world.paletted_subbox_word_unpack")
                    .requiresMods("lithium")
                    .supportedModRange("lithium", LITHIUM_VERIFIED_RANGE)
                    .summary(
                            "Exposes LithiumHashPalette.entries array for zero-virtual-dispatch sub-box unpacking (RFC-018).")
                    .build(),
            FeatureDef.builder("compat.sodium.quad_metadata_fast", Domain.D5_MESHING_CULLING, RiskBand.R3)
                    .mixins(
                            "d5_meshing.sodium_quad_metadata_fast.SodiumQuadMetadataFastMixin",
                            "d5_meshing.sodium_quad_metadata_fast.SodiumQuadAtlasFastMixin")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Pointer-identity fast paths for Sodium setItemRenderType and SodiumQuadAtlas.of, plus raw NormI8 copy in fromVanillaInternal (RFC-019).")
                    .build(),
            FeatureDef.builder("compat.sodium.directional_visgraph", Domain.D5_MESHING_CULLING, RiskBand.R3)
                    .mixins(
                            "d5_meshing.sodium_directional_visgraph.SodiumBitArrayWordsMixin",
                            "d5_meshing.sodium_directional_visgraph.SodiumDirectionalVisGraphFastMixin")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Zero-alloc worker-local scratch and early-exit face loop for Sodium DirectionalVisGraph (RFC-020).")
                    .build(),
            FeatureDef.builder("threading.sodium_worker_arbiter", Domain.D5_MESHING_CULLING, RiskBand.R1)
                    .rfc("V5-RFC-001")
                    .mixins(
                            "d5_meshing.sodium_worker_arbiter.SodiumChunkBuilderPriorityMixin",
                            "d5_meshing.sodium_worker_arbiter.SodiumChunkWorkerQosMixin",
                            "d5_meshing.sodium_worker_arbiter.SodiumAsyncCullPriorityMixin")
                    .dependsOn("threading.core_priority_arbiter")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Lowers Sodium ChunkBuilder workers to MIN_PRIORITY + EcoQoS while holding Async Cull strictly above workers to prevent priority inversion on low-core CPUs (V5-RFC-001).")
                    .build(),

            // =========================================================================
            // D6: Entities, Block Entities & Particles
            // =========================================================================
            FeatureDef.builder("particle.light_cache", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins(
                            "d6_entities.particle_light_cache.ClientLevelLightEpochMixin",
                            "d6_entities.particle_light_cache.ClientChunkCacheLightEpochMixin",
                            "d6_entities.particle_light_cache.ParticleLightCacheMixin")
                    .summary(
                            "Epoch-invalidated per-particle block light coordinate cache avoiding BlockPos allocations.")
                    .build(),
            FeatureDef.builder("particle.single_quad_fast", Domain.D6_ENTITIES_PARTICLES, RiskBand.R1)
                    .mixins("d6_entities.particle_single_quad_fast.SingleQuadParticleFastMixin")
                    .summary("Eliminates per-particle Quaternionf heap allocation in SingleQuadParticle.extract.")
                    .build(),
            FeatureDef.builder("entity.vanilla_model_part_compile", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins("d6_entities.vanilla_model_part_compile.ModelPartCubeCompileFastMixin")
                    .dependsOn("render.vanilla_buffer_builder", "render.vanilla_vertex_math")
                    .conflictsWith("sodium", "iris")
                    .summary("Zero-alloc hoisted matrix compilation for vanilla ModelPart.Cube.")
                    .build(),
            FeatureDef.builder("compat.sodium.entity_batch", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins(
                            "d6_entities.sodium_entity_batch.SodiumCubeAccessMixin",
                            "d6_entities.sodium_entity_batch.SodiumEntityRendererFastMixin",
                            "d6_entities.sodium_entity_batch.SodiumModelPartCompileFastMixin")
                    .dependsOn("render.direct_buffer_access")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Direct BufferBuilder batch writes for Sodium EntityRenderer and ModelPart compilation.")
                    .build(),
            FeatureDef.builder("compat.sodium.baked_model_encoder", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins("d6_entities.sodium_baked_model_encoder.SodiumBakedModelEncoderFastMixin")
                    .dependsOn("render.direct_buffer_access")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary("Direct BufferBuilder quad writes bypassing MemoryStack in Sodium BakedModelEncoder.")
                    .build(),
            FeatureDef.builder("compat.sodium.quad_particle_batch", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins("d6_entities.quad_particle_batch.QuadParticleBuildLayerMixin")
                    .dependsOn("render.direct_buffer_access")
                    .summary(
                            "Single-reserve batched QuadParticleRenderState.buildLayer with quaternion basis cache, superseding dead 3.5.0 renderRotatedQuad overwrite (RFC-006).")
                    .build(),
            FeatureDef.builder("threading.entityculling_arbiter", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .rfc("V5-RFC-002")
                    .mixins(
                            "d6_entities.entityculling_arbiter.EntityCullingTaskArbiterMixin",
                            "d6_entities.entityculling_arbiter.EntityCullingExtractPacingMixin")
                    .dependsOn("threading.core_priority_arbiter")
                    .requiresMods("entityculling")
                    .supportedModRange("entityculling", ENTITYCULLING_VERIFIED_RANGE)
                    .summary(
                            "Lowers EntityCulling CullThread priority + EcoQoS, extends stationary-camera sleep delay, and paces stationary Render-thread 289-chunk scans on <= 6-core CPUs (V5-RFC-001/002).")
                    .build(),
            FeatureDef.builder("particle.air_collision_fast_path", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins("d6_entities.particle_air_collision.ParticleAirCollisionMixin")
                    .summary(
                            "Sound empty-section/air collision fast path and lazy AABB materialization in Particle.move (RFC-008).")
                    .build(),
            FeatureDef.builder("compat.sodium.vertex_serializer_cache", Domain.D6_ENTITIES_PARTICLES, RiskBand.R1)
                    .mixins("d6_entities.sodium_vertex_serializer_cache.SodiumVertexSerializerCacheMixin")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Lock-free 16-slot direct-mapped identity cache ahead of Sodium VertexSerializerRegistryImpl.")
                    .build(),
            FeatureDef.builder("entity.renderer_lazy_cache", Domain.D6_ENTITIES_PARTICLES, RiskBand.R1)
                    .mixins(
                            "d6_entities.entity_renderer_lazy_cache.EntityTypeRendererCacheMixin",
                            "d6_entities.entity_renderer_lazy_cache.EntityRenderDispatcherLazyCacheMixin")
                    .summary(
                            "Lazy reload-invalidated EntityType -> EntityRenderer field cache restoring O(1) lookup under ModernFix + BadOptimizations (RFC-009).")
                    .build(),
            FeatureDef.builder("entity.shared_flags_mirror", Domain.D6_ENTITIES_PARTICLES, RiskBand.R1)
                    .mixins(
                            "d6_entities.shared_flags_mirror.EntitySharedFlagsMixin",
                            "d6_entities.shared_flags_mirror.SynchedEntityDataSharedFlagsMixin",
                            "d6_entities.shared_flags_mirror.LivingEntityGlowingFastMixin",
                            "d6_entities.shared_flags_mirror.HumanoidModelAnimFastMixin")
                    .summary(
                            "Primitive shared-flags mirror on Entity, client/effect fast path in LivingEntity.isCurrentlyGlowing, and cos reuse in HumanoidModel.setupAnim (RFC-012).")
                    .build(),
            FeatureDef.builder("compat.sodium.matrix_rotate_zyx", Domain.D6_ENTITIES_PARTICLES, RiskBand.R2)
                    .mixins("d6_entities.sodium_matrix_rotate_zyx.SodiumMatrixRotateZyxMixin")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Single-pass zero-axis-specialized ZYX rotation for PoseStack.Pose in Sodium MatrixHelper.rotateZYX (RFC-013).")
                    .build(),
            FeatureDef.builder("compat.fabric.block_model_fast_path", Domain.D6_ENTITIES_PARTICLES, RiskBand.R3)
                    .mixins(
                            "d6_entities.fabric_block_model_fast_path.SingleVariantAccessMixin",
                            "d6_entities.fabric_block_model_fast_path.WeightedVariantsAccessMixin",
                            "d6_entities.fabric_block_model_fast_path.MultiPartModelAccessMixin",
                            "d6_entities.fabric_block_model_fast_path.FabricBlockStateModelWrapperFastMixin")
                    .requiresMods("fabric-renderer-api-v1")
                    .supportedModRange("fabric-renderer-api-v1", FRAPI_VERIFIED_RANGE)
                    .summary(
                            "Pure-vanilla BlockStateModel fast path bypassing per-frame FRAPI MutableMeshImpl allocation in BlockStateModelWrapper.update (RFC-014).")
                    .build(),
            FeatureDef.builder("compat.sodium.multi_quad_batch", Domain.D6_ENTITIES_PARTICLES, RiskBand.R3)
                    .mixins(
                            "d6_entities.sodium_multi_quad_batch.SodiumEntityRendererNormalsFastMixin",
                            "d6_entities.sodium_multi_quad_batch.ItemFeatureRendererBatchMixin",
                            "d6_entities.sodium_multi_quad_batch.BlockModelFeatureRendererBatchMixin")
                    .dependsOn("render.direct_buffer_access", "compat.sodium.baked_model_encoder")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "3-axis cardinal normal reuse and hoisted-matrix multi-quad direct emission for Sodium EntityRenderer, ItemFeatureRenderer, and BlockModelFeatureRenderer (RFC-015).")
                    .build(),
            FeatureDef.builder("render.entity_pose_and_normal_fastpath", Domain.D6_ENTITIES_PARTICLES, RiskBand.R3)
                    .rfc("V5-RFC-013")
                    .mixins(
                            "d6_entities.entity_pose_fastpath.ItemStackBoundingBoxCacheMixin",
                            "d6_entities.entity_pose_fastpath.ModelFeatureRendererBatchCacheMixin",
                            "d6_entities.entity_pose_fastpath.ModelPartChildrenArrayMixin",
                            "d6_entities.entity_pose_fastpath.MinecraftEntityCacheResetMixin")
                    .summary(
                            "Direct trusted normal solver, C2-inlined Sodium cuboid batch emitter, per-frame sprite-active dedup, 2-axis Z=0 FastMatrixRotate, ItemStackRenderState AABB cache, consecutive VertexConsumer reuse, and flat ModelPart children arrays (V5-RFC-013).")
                    .build(),
            FeatureDef.builder("render.entity_gpu_part_instancing", Domain.D6_ENTITIES_PARTICLES, RiskBand.R5)
                    .rfc("V5-RFC-015")
                    .mixins(
                            "d6_entities.entity_gpu_instancing.ModelPartInstancedMeshMixin",
                            "d6_entities.entity_gpu_instancing.ModelFeatureRendererGpuInstancingMixin",
                            "d6_entities.entity_gpu_instancing.RenderTypeFeatureRendererInstancingMixin",
                            "d6_entities.entity_gpu_instancing.ShaderManagerEntityInstancingMixin")
                    .summary(
                            "Hardware-instanced ModelPart rendering using RenderPearl dual-binding VertexFormat (24 B static atlas + 64 B/instance transforms), Vulkan-only with Iris/shader/coplanar-overlay fallbacks, OnDiskCrashSentinel, and SwitchPoint breaker (V5-RFC-015).")
                    .build(),

            // =========================================================================
            // D7: UI, HUD, Text & Fonts
            // =========================================================================
            FeatureDef.builder("ui.gui_renderer_cache", Domain.D7_UI_TEXT, RiskBand.R2)
                    .mixins("d7_ui.gui_renderer_cache.GuiRendererMixin")
                    .summary("Caches compiled pipeline lookups and GpuBuffer slices across GuiRenderer batches.")
                    .build(),
            FeatureDef.builder("compat.sodium.baked_glyph_fast", Domain.D7_UI_TEXT, RiskBand.R2)
                    .mixins("d7_ui.sodium_baked_glyph_fast.SodiumBakedGlyphFastMixin")
                    .dependsOn("render.direct_buffer_access")
                    .requiresMods("sodium")
                    .supportedModRange("sodium", SODIUM_VERIFIED_RANGE)
                    .summary(
                            "Eliminates CallbackInfo allocation and writes glyphs directly to BufferBuilder with Sodium.")
                    .build(),
            FeatureDef.builder("ui.font_ascii_cache", Domain.D7_UI_TEXT, RiskBand.R1)
                    .mixins(
                            "d7_ui.font_ascii_cache.CachedFontProviderMixin",
                            "d7_ui.font_ascii_cache.FontSetAsciiMixin",
                            "d7_ui.font_ascii_cache.FontSetSourceAsciiMixin")
                    .summary(
                            "Direct 256-entry ASCII glyph cache on FontSet.Source and identity fast path on CachedFontProvider (RFC-001).")
                    .build(),
            FeatureDef.builder("ui.glyph_pose_scratch", Domain.D7_UI_TEXT, RiskBand.R1)
                    .mixins(
                            "d7_ui.glyph_pose_scratch.BakedSheetEffectInstance2dMixin",
                            "d7_ui.glyph_pose_scratch.BakedSheetGlyphInstance2dMixin",
                            "d7_ui.glyph_pose_scratch.GlyphRenderStateMixin",
                            "d7_ui.glyph_pose_scratch.GuiRendererPrepareTextMixin")
                    .dependsOn("render.direct_buffer_access")
                    .summary(
                            "Zero-alloc 2D Matrix3x2fc GUI glyph/effect rendering and reusable GuiRenderer glyph visitor (RFC-002).")
                    .build(),
            FeatureDef.builder("ui.text_outline_single_pass", Domain.D7_UI_TEXT, RiskBand.R2)
                    .mixins(
                            "d7_ui.text_outline_single_pass.FontFastOutlineMixin",
                            "d7_ui.text_outline_single_pass.PreparedTextBuilderFastMixin",
                            "d7_ui.text_outline_single_pass.TextFeatureGlyphRendererMixin",
                            "d7_ui.text_outline_single_pass.TextFeatureRendererFastMixin")
                    .dependsOn("render.direct_buffer_access")
                    .summary(
                            "Single-pass direct text and 8x-outline emission in TextFeatureRenderer and zero-Style.withColor Font.prepare8xTextOutline (RFC-003).")
                    .build(),
            FeatureDef.builder("ui.item_render_state_pool", Domain.D7_UI_TEXT, RiskBand.R2)
                    .mixins(
                            "d7_ui.item_render_state_pool.DynamicAtlasAllocatorKeyCopyMixin",
                            "d7_ui.item_render_state_pool.GuiGraphicsExtractorItemPoolMixin",
                            "d7_ui.item_render_state_pool.GuiRendererOversizedKeyCopyMixin",
                            "d7_ui.item_render_state_pool.TrackingItemStackRenderStateMixin")
                    .dependsOn("render.frame_arena")
                    .summary(
                            "Pools TrackingItemStackRenderState in IjwfpsRenderFrameArena with copy-key-on-miss protection in DynamicAtlasAllocator and GuiRenderer (RFC-004).")
                    .build(),
            FeatureDef.builder("render.text_pass_uninterleave", Domain.D7_UI_TEXT, RiskBand.R2)
                    .rfc("V5-RFC-007")
                    .mixins(
                            "d7_ui.text_pass_uninterleave.RenderTypeGroupReorderAccessMixin",
                            "d7_ui.text_pass_uninterleave.RenderTypeFeatureRendererAccessMixin",
                            "d7_ui.text_pass_uninterleave.TextFeatureUninterleaveMixin")
                    .dependsOn("ui.text_outline_single_pass")
                    .summary(
                            "Two-pass glowing text un-interleaving (all NORMAL outlines then all POLYGON_OFFSET foregrounds) when Group.canReorder is true, keeping RFC-040 zero-copy staging active on 100% of frames (V5-RFC-007).")
                    .build(),
            FeatureDef.builder("render.retained_sign_text_geometry", Domain.D7_UI_TEXT, RiskBand.R4)
                    .rfc("V5-RFC-008")
                    .mixins(
                            "d7_ui.retained_sign_text.FontTextureEpochMixin",
                            "d7_ui.retained_sign_text.FontManagerEpochMixin",
                            "d7_ui.retained_sign_text.MinecraftTextCacheResetMixin")
                    .dependsOn("ui.text_outline_single_pass")
                    .summary(
                            "Local-space retained glyph-quad geometry cache with 2-hit pose-matched native slab copy and strict font/atlas/level invalidation for static 3D signs and text (V5-RFC-008).")
                    .build(),

            // =========================================================================
            // D9: Server Tick Loop, Chunk Scheduling & Concurrency
            // =========================================================================
            FeatureDef.builder("server.chunk_cache_spatial", Domain.D9_SERVER_TICK, RiskBand.R2)
                    .mixins(
                            "d9_server.chunk_cache_spatial.ServerChunkCacheSpatialMixin",
                            "d9_server.chunk_cache_spatial.ServerLevelSpatialChunkMixin")
                    .summary(
                            "Zero-allocation 8x8 direct-mapped spatial FULL-chunk cache routed via ServerLevel.getChunk, cleared on ServerChunkCache.clearCache() (RFC-030).")
                    .build(),

            // =========================================================================
            // D10: World Mechanics, Palettes, AI, Entities & Lighting
            // =========================================================================
            FeatureDef.builder("world.paletted_container", Domain.D10_WORLD_MECHANICS, RiskBand.R2)
                    .mixins("d10_world.paletted_container.PalettedContainerFastMixin")
                    .summary("Specialized shift-indexed PalettedContainer.get and bulk sub-box unpacking.")
                    .build(),
            FeatureDef.builder("world.simple_bit_storage", Domain.D10_WORLD_MECHANICS, RiskBand.R1)
                    .mixins("d10_world.simple_bit_storage.SimpleBitStorageNoValidationMixin")
                    .conflictsWith("lithium")
                    .summary(
                            "Removes Long varargs autoboxing in SimpleBitStorage bounds checks (Vanilla without Lithium).")
                    .build(),
            FeatureDef.builder("world.entity_fluid_interaction", Domain.D10_WORLD_MECHANICS, RiskBand.R1)
                    .mixins("d10_world.entity_fluid_interaction.EntityFluidInteractionFastMixin")
                    .summary("Eliminates ArrayList iterator allocations for dry entities in EntityFluidInteraction.")
                    .build(),
            FeatureDef.builder("ai.nearest_item_min_scan", Domain.D10_WORLD_MECHANICS, RiskBand.R1)
                    .mixins("d10_world.nearest_item_min_scan.NearestItemSensorFastMixin")
                    .summary(
                            "Replaces O(N log N) TimSort + Stream in NearestItemSensor.doTick with a tie-exact O(N) minimum-distance scan (RFC-022).")
                    .build(),
            FeatureDef.builder("world.entity_block_effects_fast", Domain.D10_WORLD_MECHANICS, RiskBand.R1)
                    .mixins(
                            "d10_world.entity_block_effects_fast.StepBasedCollectorFastMixin",
                            "d10_world.entity_block_effects_fast.EntityBlockEffectsFastMixin")
                    .summary(
                            "Guards empty StepBasedCollector flushes, reorders Entity.isOnFire(), and reuses a reentrancy-safe BlockStepVisitor in Entity.checkInsideBlocks (RFC-024).")
                    .build(),
            FeatureDef.builder("ai.pathfinder_zero_alloc", Domain.D10_WORLD_MECHANICS, RiskBand.R2)
                    .mixins(
                            "d10_world.pathfinder_zero_alloc.WalkNodeEvaluatorZeroAllocMixin",
                            "d10_world.pathfinder_zero_alloc.PathFinderZeroAllocMixin")
                    .summary(
                            "Zero-alloc BlockPos reuse, 32-bit PathType bitmask, lambda-free path-type cache, and linear PathFinder reconstruction (RFC-025).")
                    .build(),
            FeatureDef.builder("ai.nearest_living_and_brain", Domain.D10_WORLD_MECHANICS, RiskBand.R2)
                    .mixins(
                            "d10_world.nearest_living_and_brain.NearestLivingEntitySensorFastMixin",
                            "d10_world.nearest_living_and_brain.NearestVisibleLivingEntitiesLazyMixin",
                            "d10_world.nearest_living_and_brain.BrainMemorySlotAccessMixin",
                            "d10_world.nearest_living_and_brain.BehaviorBuilderPureMemoryFastMixin")
                    .summary(
                            "Stable Schwartzian sort in NearestLivingEntitySensor, lazy line-of-sight cache, and zero-Optional Brain MemorySlot checks in BehaviorBuilder (RFC-026).")
                    .build(),
            FeatureDef.builder("lighting.propagation_fast_path", Domain.D10_WORLD_MECHANICS, RiskBand.R2)
                    .mixins(
                            "d10_world.lighting_propagation_fast_path.DataLayerStorageMapFastMixin",
                            "d10_world.lighting_propagation_fast_path.LayerLightSectionStorageFastMixin",
                            "d10_world.lighting_propagation_fast_path.LightEngineStateMixin",
                            "d10_world.lighting_propagation_fast_path.BlockLightEngineFastMixin",
                            "d10_world.lighting_propagation_fast_path.SkyLightEngineFastMixin")
                    .summary(
                            "Inline scalar MRU in DataLayerStorageMap, COW-safe writable/affected caches, and interior 1..14 DataLayer/LightChunk hoisting in BlockLightEngine & SkyLightEngine (RFC-028).")
                    .build(),
            FeatureDef.builder("light.incremental_paged_storage", Domain.D10_WORLD_MECHANICS, RiskBand.R3)
                    .rfc("V5-RFC-003")
                    .mixins(
                            "d10_world.incremental_paged_light.DataLayerStorageMapPagedMixin",
                            "d10_world.incremental_paged_light.BlockLightMapCopyPagedMixin",
                            "d10_world.incremental_paged_light.SkyLightMapCopyPagedMixin")
                    .dependsOn("lighting.propagation_fast_path")
                    .summary(
                            "O(Delta) Copy-on-Write 4x4x4 paged light section storage eliminating full Long2ObjectOpenHashMap.clone() churn on swapSectionMap() (V5-RFC-003).")
                    .build(),

            // =========================================================================
            // D11: Worldgen, Noise & Biomes
            // =========================================================================
            FeatureDef.builder("worldgen.perlin_noise", Domain.D11_WORLDGEN, RiskBand.R2)
                    .mixins(
                            "d11_worldgen.perlin_noise.GradientNoiseAccessor",
                            "d11_worldgen.perlin_noise.PerlinNoiseMixin",
                            "d11_worldgen.perlin_noise.SmearedPerlinNoiseMixin")
                    .summary("Y/Z table hoisting and flattened gradient LUTs for PerlinNoise and SmearedPerlinNoise.")
                    .build(),
            FeatureDef.builder("worldgen.vertical_gradient", Domain.D11_WORLDGEN, RiskBand.R1)
                    .mixins(
                            "d11_worldgen.vertical_gradient.XoroshiroFactoryAccessor",
                            "d11_worldgen.vertical_gradient.VerticalGradientConditionMixin")
                    .summary("Allocation-free positional Xoroshiro128++ evaluation in VerticalGradientCondition.")
                    .build(),
            FeatureDef.builder("worldgen.ore_feature", Domain.D11_WORLDGEN, RiskBand.R2)
                    .mixins("d11_worldgen.ore_feature.OreFeatureFastMixin")
                    .summary(
                            "Thread-local scratch arrays eliminating per-vein double[]/int[] allocations in OreFeature.")
                    .build(),
            FeatureDef.builder("worldgen.biome_resolver", Domain.D11_WORLDGEN, RiskBand.R2)
                    .mixins("d11_worldgen.biome_resolver.CachedChunkBiomeResolverMixin")
                    .summary("Eliminates ObjectArraySet allocations per section in CachedChunkBiomeResolver.")
                    .build(),
            FeatureDef.builder("worldgen.climate_rtree", Domain.D11_WORLDGEN, RiskBand.R1)
                    .mixins("d11_worldgen.climate_rtree.ClimateRTreeMixin")
                    .summary("Eliminates per-query long[7] allocation in Climate.RTree.search.")
                    .build(),
            FeatureDef.builder("worldgen.aquifer_column_cache", Domain.D11_WORLDGEN, RiskBand.R2)
                    .rfc("RFC-033")
                    .mixins("d11_worldgen.aquifer_column_cache.NoiseBasedAquiferFastMixin")
                    .summary(
                            "12-cell horizontal aquifer column cache, reused MutableDouble scratch, and primitive surfaceLevelCache lookup (RFC-033).")
                    .build(),
            FeatureDef.builder("worldgen.ore_vein_and_density_pool", Domain.D11_WORLDGEN, RiskBand.R2)
                    .rfc("RFC-034")
                    .mixins(
                            "d11_worldgen.ore_vein_and_density_pool.MaterialRuleContextPoolMixin",
                            "d11_worldgen.ore_vein_and_density_pool.PrefillableDensityGetterPoolMixin",
                            "d11_worldgen.ore_vein_and_density_pool.OreVeinRuleLazyMixin",
                            "d11_worldgen.ore_vein_and_density_pool.ChunkTerrainBuilderPoolReleaseMixin")
                    .summary(
                            "Lazy OreVeinRule richness prefill with empty-chunk short-circuit and bounded worker-thread DensityBuffer pooling (RFC-034).")
                    .build(),
            FeatureDef.builder("worldgen.biome_and_rtree_soa", Domain.D11_WORLDGEN, RiskBand.R2)
                    .rfc("RFC-035")
                    .mixins(
                            "d11_worldgen.biome_and_rtree_soa.BiomeManagerFiddleFastMixin",
                            "d11_worldgen.biome_and_rtree_soa.CachedChunkBiomeResolverLazyMixin",
                            "d11_worldgen.biome_and_rtree_soa.ChunkGeneratorBiomePoolMixin",
                            "d11_worldgen.biome_and_rtree_soa.ClimateParameterListFastMixin",
                            "d11_worldgen.biome_and_rtree_soa.ClimateRTreeDirectSearchMixin",
                            "d11_worldgen.biome_and_rtree_soa.ClimateRTreeNodeFastMixin",
                            "d11_worldgen.biome_and_rtree_soa.ClimateRTreeSubTreeFastMixin",
                            "d11_worldgen.biome_and_rtree_soa.MultiNoiseBiomeSourceFastMixin")
                    .dependsOn("worldgen.biome_resolver", "worldgen.climate_rtree")
                    .summary(
                            "Contiguous SoA Climate.RTree search with monotonic early-exit, zero-TargetPoint MultiNoiseBiomeSource, lazy/hoisted CachedChunkBiomeResolver fiddle, and bitmask BiomeManager.getFiddle (RFC-035).")
                    .build(),
            FeatureDef.builder("worldgen.terrain_material_rules", Domain.D11_WORLDGEN, RiskBand.R3)
                    .rfc("RFC-036")
                    .mixins(
                            "d11_worldgen.terrain_material_rules.MaterialRuleContextUpdateAccessor",
                            "d11_worldgen.terrain_material_rules.LazyYConditionFastMixin",
                            "d11_worldgen.terrain_material_rules.LazyXZConditionFastMixin",
                            "d11_worldgen.terrain_material_rules.SequenceRuleFastMixin",
                            "d11_worldgen.terrain_material_rules.ConditionRuleFastMixin",
                            "d11_worldgen.terrain_material_rules.ChunkTerrainBuilderFastColumnMixin")
                    .summary(
                            "Primitive LazyY/LazyXZCondition fields eliminating G1GC write barriers, flat SequenceRule and fused Condition+BlockRule evaluators, and section-hoisted ChunkTerrainBuilder.fillColumn (RFC-036).")
                    .build(),

            // =========================================================================
            // D12: Serialization, NBT & Disk I/O
            // =========================================================================
            FeatureDef.builder("compat.lithium.compound_tag_small_map", Domain.D12_NET_IO, RiskBand.R2)
                    .mixins(
                            "d12_io.lithium_compound_tag_small_map.LithiumCompoundTagSmallMapMixin",
                            "d12_io.lithium_compound_tag_small_map.LithiumCompoundTagTypeSmallMapMixin")
                    .requiresMods("lithium")
                    .supportedModRange("lithium", LITHIUM_VERIFIED_RANGE)
                    .summary(
                            "Replaces Lithium's eager 32-slot CompoundTag map with lazy 4-entry inline IjwfpsSmallTagMap.")
                    .build(),
            FeatureDef.builder("io.chunk_serialize_direct_nbt", Domain.D12_NET_IO, RiskBand.R2)
                    .mixins("d12_io.chunk_serialize_direct_nbt.SerializableChunkDataDirectNbtMixin")
                    .summary(
                            "Direct NBT section serializer with external ID-indexed immutable BlockState/Biome Tag caches bypassing DFU RecordCodecBuilder/NbtOps (RFC-031).")
                    .build(),
            FeatureDef.builder("net.singleplayer_chunk_loopback", Domain.D12_NET_IO, RiskBand.R3)
                    .rfc("V5-RFC-012")
                    .mixins(
                            "d8_network.chunk_loopback.ClientPacketListenerLoopbackMixin",
                            "d8_network.chunk_loopback.ClientboundChunkDataLoopbackMixin",
                            "d8_network.chunk_loopback.LevelChunkLoopbackMixin",
                            "d8_network.chunk_loopback.LevelChunkSectionLoopbackMixin",
                            "d8_network.chunk_loopback.PacketEncoderLoopbackMixin",
                            "d8_network.chunk_loopback.PlayerChunkSenderLoopbackMixin")
                    .summary(
                            "Zero-wire singleplayer LocalChannel chunk and light loopback via immutable section snapshots, lazy wire fallback, and in-place client apply (V5-RFC-012).")
                    .build());

    private FeatureRegistry() {}

    public static List<FeatureDef> all() {
        return FEATURES;
    }
}
