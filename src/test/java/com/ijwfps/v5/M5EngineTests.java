package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.render.CardinalNormalCache;
import com.ijwfps.core.render.FastMatrixRotate;
import com.ijwfps.core.render.SodiumEntityCuboidBatchEmitter;
import com.ijwfps.engine.entity.EntityCacheLifecycle;
import com.ijwfps.engine.entity.EntityGpuInstancer;
import com.ijwfps.engine.entity.InstancedEntityPipelines;
import com.ijwfps.engine.entity.ItemBoundingBoxCache;
import com.ijwfps.engine.entity.StaticPartMeshAtlas;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.EnumSet;
import java.util.Map;
import java.util.Random;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * S0 offline verification suite for Milestone M5 Stage A ({@code V5-RFC-013}, {@code V5-RFC-014}).
 */
final class M5EngineTests {

    @Property(tries = 250)
    void rfc013CardinalNormalCacheMatchesMatrixHelperExactAcrossBothOrderings(
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float rz,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float ry,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float rx,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sx,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sy,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sz,
            @ForAll boolean trusted) {
        Matrix3f norm = new Matrix3f().rotateZYX(rz, ry, rx);
        if (!trusted) {
            norm.scale(sx, sy, sz);
        }

        int[] entityNormals = CardinalNormalCache.syncEntityNormals(norm, trusted);
        Direction[] entityOrder = {
            Direction.DOWN, Direction.UP, Direction.EAST, Direction.NORTH, Direction.WEST, Direction.SOUTH
        };
        for (int i = 0; i < 6; i++) {
            assertEquals(
                    MatrixHelper.transformNormal(norm, trusted, entityOrder[i]),
                    entityNormals[i],
                    "Entity normal mismatch for " + entityOrder[i]);
        }

        int[] quadNormals = CardinalNormalCache.syncQuadNormals(norm, trusted);
        ModelQuadFacing[] quadOrder = {
            ModelQuadFacing.POS_X,
            ModelQuadFacing.POS_Y,
            ModelQuadFacing.POS_Z,
            ModelQuadFacing.NEG_X,
            ModelQuadFacing.NEG_Y,
            ModelQuadFacing.NEG_Z
        };
        for (int i = 0; i < 6; i++) {
            assertEquals(
                    MatrixHelper.transformNormal(norm, trusted, quadOrder[i].getPackedAlignedNormal()),
                    quadNormals[i],
                    "Quad normal mismatch for " + quadOrder[i]);
        }
    }

    @Property(tries = 250)
    void rfc013TwoAxisZ0RotateMatchesJomlExactPropertiesAndMatrix(
            @ForAll @FloatRange(min = -6.28F, max = 6.28F) float ay,
            @ForAll @FloatRange(min = -6.28F, max = 6.28F) float ax,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float tx,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float ty,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float tz) {
        Matrix4f expectedPose = new Matrix4f().translate(tx, ty, tz).rotateY(0.37F);
        Matrix3f expectedNorm = new Matrix3f().rotateY(0.37F);
        Matrix4f actualPose = new Matrix4f(expectedPose);
        Matrix3f actualNorm = new Matrix3f(expectedNorm);

        expectedPose.rotateZYX(0.0F, ay, ax);
        expectedNorm.rotateZYX(0.0F, ay, ax);
        FastMatrixRotate.rotateZYX(actualPose, actualNorm, 0.0F, ay, ax);

        if (ay != 0.0F || ax != 0.0F) {
            assertEquals(expectedPose.properties(), actualPose.properties());
        }
        assertEquals(expectedPose.m00(), actualPose.m00(), 1.0E-5F);
        assertEquals(expectedPose.m01(), actualPose.m01(), 1.0E-5F);
        assertEquals(expectedPose.m02(), actualPose.m02(), 1.0E-5F);
        assertEquals(expectedPose.m10(), actualPose.m10(), 1.0E-5F);
        assertEquals(expectedPose.m11(), actualPose.m11(), 1.0E-5F);
        assertEquals(expectedPose.m12(), actualPose.m12(), 1.0E-5F);
        assertEquals(expectedPose.m20(), actualPose.m20(), 1.0E-5F);
        assertEquals(expectedPose.m21(), actualPose.m21(), 1.0E-5F);
        assertEquals(expectedPose.m22(), actualPose.m22(), 1.0E-5F);
        assertEquals(expectedNorm.m00, actualNorm.m00, 1.0E-5F);
        assertEquals(expectedNorm.m11, actualNorm.m11, 1.0E-5F);
        assertEquals(expectedNorm.m22, actualNorm.m22, 1.0E-5F);
    }

    @Property(tries = 100)
    void rfc013CuboidEmitterMatchesSodiumReferenceBitExact(@ForAll long seed, @ForAll boolean mirror) {
        Random rng = new Random(seed);
        EnumSet<Direction> visibleFaces = EnumSet.noneOf(Direction.class);
        for (Direction d : Direction.values()) {
            if (rng.nextBoolean()) {
                visibleFaces.add(d);
            }
        }
        if (visibleFaces.isEmpty()) {
            visibleFaces.add(Direction.UP);
        }
        ModelCuboid cuboid = new ModelCuboid(
                rng.nextInt(32),
                rng.nextInt(32),
                rng.nextFloat() * 8.0F - 4.0F,
                rng.nextFloat() * 8.0F - 4.0F,
                rng.nextFloat() * 8.0F - 4.0F,
                rng.nextFloat() * 8.0F + 1.0F,
                rng.nextFloat() * 8.0F + 1.0F,
                rng.nextFloat() * 8.0F + 1.0F,
                0.0F,
                0.0F,
                0.0F,
                mirror,
                64.0F,
                64.0F,
                visibleFaces);

        PoseStack stack = new PoseStack();
        stack.translate(rng.nextFloat() * 10.0F - 5.0F, rng.nextFloat() * 10.0F - 5.0F, rng.nextFloat() * 10.0F - 5.0F);
        FastMatrixRotate.rotateZYX(
                stack.last(), rng.nextFloat() * 3.0F, rng.nextFloat() * 3.0F, rng.nextFloat() * 3.0F);
        PoseStack.Pose pose = stack.last();

        int abgr = 0xFF112233;
        int overlay = 0x000A0000;
        int light = 0x00F000E0;

        long outBuf = MemoryUtil.nmemCalloc(24L, 36L);
        try {
            SodiumEntityCuboidBatchEmitter.emitAll(outBuf, pose, new ModelCuboid[] {cuboid}, 1, abgr, overlay, light);

            // Compute exact Sodium reference corners & normals
            Matrix4f m = pose.pose();
            float ox = cuboid.originX, oy = cuboid.originY, oz = cuboid.originZ;
            float sx = cuboid.sizeX, sy = cuboid.sizeY, sz = cuboid.sizeZ;
            float[] rx = new float[8];
            float[] ry = new float[8];
            float[] rz = new float[8];
            rx[0] = MatrixHelper.transformPositionX(m, ox, oy, oz);
            ry[0] = MatrixHelper.transformPositionY(m, ox, oy, oz);
            rz[0] = MatrixHelper.transformPositionZ(m, ox, oy, oz);
            float dx0 = m.m00() * sx, dy0 = m.m01() * sx, dz0 = m.m02() * sx;
            float dx1 = m.m10() * sy, dy1 = m.m11() * sy, dz1 = m.m12() * sy;
            float dx2 = m.m20() * sz, dy2 = m.m21() * sz, dz2 = m.m22() * sz;
            rx[1] = rx[0] + dx0;
            ry[1] = ry[0] + dy0;
            rz[1] = rz[0] + dz0;
            rx[2] = rx[1] + dx1;
            ry[2] = ry[1] + dy1;
            rz[2] = rz[1] + dz1;
            rx[3] = rx[0] + dx1;
            ry[3] = ry[0] + dy1;
            rz[3] = rz[0] + dz1;
            rx[4] = rx[0] + dx2;
            ry[4] = ry[0] + dy2;
            rz[4] = rz[0] + dz2;
            rx[5] = rx[1] + dx2;
            ry[5] = ry[1] + dy2;
            rz[5] = rz[1] + dz2;
            rx[6] = rx[2] + dx2;
            ry[6] = ry[2] + dy2;
            rz[6] = rz[2] + dz2;
            rx[7] = rx[3] + dx2;
            ry[7] = ry[3] + dy2;
            rz[7] = rz[3] + dz2;

            Direction[] dOrder = {
                Direction.DOWN, Direction.UP, Direction.EAST, Direction.NORTH, Direction.WEST, Direction.SOUTH
            };
            int[] refNorms = new int[6];
            for (int i = 0; i < 6; i++) {
                refNorms[i] = MatrixHelper.transformNormal(pose.normal(), pose.trustedNormals, dOrder[i]);
            }

            long p = outBuf;
            for (int face = 0; face < 6; face++) {
                if (!cuboid.shouldDrawFace(face)) {
                    continue;
                }
                int expectedNorm = refNorms[cuboid.normals[face]];
                for (int k = 0; k < 4; k++) {
                    int idx = (face << 2) + k;
                    int vi = cuboid.positions[idx];
                    assertEquals(Float.floatToRawIntBits(rx[vi]), Float.floatToRawIntBits(MemoryUtil.memGetFloat(p)));
                    assertEquals(
                            Float.floatToRawIntBits(ry[vi]), Float.floatToRawIntBits(MemoryUtil.memGetFloat(p + 4L)));
                    assertEquals(
                            Float.floatToRawIntBits(rz[vi]), Float.floatToRawIntBits(MemoryUtil.memGetFloat(p + 8L)));
                    assertEquals(abgr, MemoryUtil.memGetInt(p + 12L));
                    assertEquals(cuboid.textures[idx], MemoryUtil.memGetLong(p + 16L));
                    assertEquals(overlay, MemoryUtil.memGetInt(p + 24L));
                    assertEquals(light, MemoryUtil.memGetInt(p + 28L));
                    assertEquals(expectedNorm, MemoryUtil.memGetInt(p + 32L));
                    p += 36L;
                }
            }
        } finally {
            MemoryUtil.nmemFree(outBuf);
        }
    }

    @Test
    void rfc013ItemBoundingBoxCacheStoresHitsAndInvalidatesCleanly() {
        Vector3fc[] extents = {new Vector3f(0, 0, 0), new Vector3f(1, 1, 1)};
        ItemTransform transform = ItemTransform.NO_TRANSFORM;
        AABB box = new AABB(0, 0, 0, 1, 1, 1);

        EntityCacheLifecycle.invalidateAll();
        assertNull(ItemBoundingBoxCache.get(extents, transform, false));
        ItemBoundingBoxCache.put(extents, transform, false, box);
        assertSame(box, ItemBoundingBoxCache.get(extents, transform, false));
        assertNull(ItemBoundingBoxCache.get(extents, transform, true));

        EntityCacheLifecycle.invalidateAll();
        assertNull(ItemBoundingBoxCache.get(extents, transform, false));
    }

    @Test
    void rfc015InstancedFormatsAndBinaryPackersMatchSpecExact() {
        assertEquals(24, InstancedEntityPipelines.MODEL_PART_VERTEX_FORMAT.getVertexSize());
        assertEquals(0, InstancedEntityPipelines.MODEL_PART_VERTEX_FORMAT.getStepRate());
        assertEquals(
                3,
                InstancedEntityPipelines.MODEL_PART_VERTEX_FORMAT.getElements().size());

        assertEquals(64, InstancedEntityPipelines.INSTANCE_VERTEX_FORMAT.getVertexSize());
        assertEquals(1, InstancedEntityPipelines.INSTANCE_VERTEX_FORMAT.getStepRate());
        assertEquals(
                7, InstancedEntityPipelines.INSTANCE_VERTEX_FORMAT.getElements().size());

        // ARGB 0xAARRGGBB -> ABGR 0xAABBGGRR
        assertEquals(0xFF332211, EntityGpuInstancer.argbToAbgr(0xFF112233));
        assertEquals(0x8000FF44, EntityGpuInstancer.argbToAbgr(0x8044FF00));
        assertEquals(0xFFFFFFFF, EntityGpuInstancer.argbToAbgr(0xFFFFFFFF));

        // SNORM8 normal packing
        assertEquals(0x0000007F, StaticPartMeshAtlas.packNormalSnorm8(1.0F, 0.0F, 0.0F));
        assertEquals(0x00007F00, StaticPartMeshAtlas.packNormalSnorm8(0.0F, 1.0F, 0.0F));
        assertEquals(0x007F0000, StaticPartMeshAtlas.packNormalSnorm8(0.0F, 0.0F, 1.0F));
        assertEquals(0x00008100, StaticPartMeshAtlas.packNormalSnorm8(0.0F, -1.0F, 0.0F));

        // Reverse-Z DepthStencilState.DEFAULT (GREATER_THAN_OR_EQUAL, writeDepth=true) MUST be accepted!
        RenderPipeline opaqueEntity = RenderPipeline.builder()
                .withLocation("pipeline/test_entity_cutout")
                .withVertexShader("core/entity")
                .withFragmentShader("core/entity")
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withShaderDefine("ALPHA_CUTOUT", 0.1F)
                .build();
        RenderPipeline instTwin = InstancedEntityPipelines.getOrCreateInstanced(opaqueEntity);
        assertNotNull(instTwin, "Reverse-Z DepthStencilState.DEFAULT entity pipeline must produce an instanced twin");
        assertEquals(InstancedEntityPipelines.MODEL_PART_VERTEX_FORMAT, instTwin.getVertexFormatBinding(0));
        assertEquals(InstancedEntityPipelines.INSTANCE_VERTEX_FORMAT, instTwin.getVertexFormatBinding(1));
        assertEquals(
                InstancedEntityPipelines.INSTANCED_ENTITY_VSH,
                instTwin.getShaders().get(com.mojang.renderpearl.api.pipeline.ShaderType.VERTEX));

        // Coplanar EQUAL overlay & non-depth-writing pipelines MUST be rejected
        RenderPipeline equalOverlay = RenderPipeline.builder()
                .withLocation("pipeline/test_armor_decal")
                .withVertexShader("core/entity")
                .withFragmentShader("core/entity")
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(new DepthStencilState(CompareOp.EQUAL, false))
                .build();
        assertNull(InstancedEntityPipelines.getOrCreateInstanced(equalOverlay));

        RenderPipeline noDepthWrite = RenderPipeline.builder()
                .withLocation("pipeline/test_eyes")
                .withVertexShader("core/entity")
                .withFragmentShader("core/entity")
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                .build();
        assertNull(InstancedEntityPipelines.getOrCreateInstanced(noDepthWrite));
        InstancedEntityPipelines.clearCache();
    }

    @Test
    void m5FeaturesResolveCleanlyOnVanillaAndModdedStacks() {
        ModEnvironment vanilla = ModEnvironment.ofVersions(Map.of());
        FeatureResolver.ResolutionResult vanillaRes = FeatureResolver.resolve(
                FeatureRegistry.all(), vanilla, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(vanillaRes.isFeatureEnabled("render.entity_pose_and_normal_fastpath"));
        assertTrue(vanillaRes.isFeatureEnabled("render.entity_gpu_part_instancing"));

        ModEnvironment modded = ModEnvironment.ofVersions(Map.of("sodium", "0.9.4+mc26.4"));
        FeatureResolver.ResolutionResult moddedRes = FeatureResolver.resolve(
                FeatureRegistry.all(), modded, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(moddedRes.isFeatureEnabled("render.entity_pose_and_normal_fastpath"));
        assertTrue(moddedRes.isFeatureEnabled("render.entity_gpu_part_instancing"));
    }
}
