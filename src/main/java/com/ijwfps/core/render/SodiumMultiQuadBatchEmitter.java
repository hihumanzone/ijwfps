package com.ijwfps.core.render;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.IjwfpsSodiumEntityBatch;
import com.ijwfps.engine.entity.EntityCacheLifecycle;
import com.ijwfps.engine.entity.EntityFastPathConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.List;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

/**
 * Hoisted-matrix, single-reserve multi-quad {@link EntityVertex} batch emitter for Sodium-backed
 * {@code ItemFeatureRenderer} and {@code BlockModelFeatureRenderer} ({@code RFC-015} + {@code V5-RFC-013}).
 *
 * <p>Uses {@link CardinalNormalCache} indexed directly by Sodium's precomputed
 * {@link BakedQuadView#sodium$getNormalFace()} ordinal ({@code 0..5} cardinal, {@code 6} general),
 * completely eliminating the mispredicted 6-branch normal ladder ({@code 9.15%} Tier-H Render CPU),
 * and keeps all inner loops strictly below HotSpot C2's {@code 325 B} inline threshold.
 */
public final class SodiumMultiQuadBatchEmitter {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int SPRITE_DEDUP_SIZE = 64;
    private static final int SPRITE_DEDUP_MASK = SPRITE_DEDUP_SIZE - 1;
    private static final TextureAtlasSprite[] SEEN_SPRITES = new TextureAtlasSprite[SPRITE_DEDUP_SIZE];
    private static final int[] SEEN_SPRITE_EPOCH = new int[SPRITE_DEDUP_SIZE];

    static {
        EntityCacheLifecycle.registerInvalidationListener(() -> {
            Arrays.fill(SEEN_SPRITES, null);
            Arrays.fill(SEEN_SPRITE_EPOCH, 0);
        });
        try {
            Class.forName(BakedModelEncoder.class.getName(), true, SodiumMultiQuadBatchEmitter.class.getClassLoader());
        } catch (Throwable ignored) {
        }
    }

    private SodiumMultiQuadBatchEmitter() {}

    /**
     * Marks {@code sprite} active at most once per frame per unique sprite identity, eliminating
     * redundant {@code SpriteUtil.markSpriteActive -> Iris iris$onTailMarkActive} overhead across
     * hundreds of duplicate item/block entities while preserving 100% animation & Iris PBR parity.
     */
    private static void markSpriteActiveDedup(TextureAtlasSprite sprite) {
        if (EntityFastPathConfig.isEnabled()) {
            int epoch = EntityCacheLifecycle.frameEpoch();
            int slot = (System.identityHashCode(sprite) * 0x9E3779B9) >>> 26 & SPRITE_DEDUP_MASK;
            if (SEEN_SPRITES[slot] == sprite && SEEN_SPRITE_EPOCH[slot] == epoch) {
                return;
            }
            SEEN_SPRITES[slot] = sprite;
            SEEN_SPRITE_EPOCH[slot] = epoch;
        }
        SpriteUtil.INSTANCE.markSpriteActive(sprite);
    }

    /**
     * Computes all 6 cardinal transformed packed normals ({@code [DOWN, UP, EAST, NORTH, WEST, SOUTH]})
     * using only 3 axis transforms and {@link NormI8#flipPacked} for the 3 opposite faces.
     */
    public static void computeSixCardinalNormals(Matrix3f normal, boolean trustedNormals, int[] out) {
        int up = transformAxis(normal.m10, normal.m11, normal.m12, trustedNormals);
        int east = transformAxis(normal.m00, normal.m01, normal.m02, trustedNormals);
        int south = transformAxis(normal.m20, normal.m21, normal.m22, trustedNormals);
        out[0] = NormI8.flipPacked(up); // DOWN
        out[1] = up; // UP
        out[2] = east; // EAST
        out[3] = NormI8.flipPacked(south); // NORTH
        out[4] = NormI8.flipPacked(east); // WEST
        out[5] = south; // SOUTH
    }

    public static int transformAxis(float x, float y, float z, boolean trustedNormals) {
        if (!trustedNormals) {
            float inv = org.joml.Math.invsqrt(org.joml.Math.fma(x, x, org.joml.Math.fma(y, y, z * z)));
            x *= inv;
            y *= inv;
            z *= inv;
        }
        return NormI8.pack(x, y, z);
    }

    /**
     * Emits {@code quads[start..end)} in a single direct buffer reservation with hoisted pose and
     * O(1) {@code ModelQuadFacing}-indexed cardinal normals.
     */
    public static boolean tryEmitItemRunDirect(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            List<BakedQuad> quads,
            int start,
            int end,
            int[] tintLayers,
            int baseLight,
            int overlay) {
        int count = end - start;
        if (count <= 0) {
            return true;
        }
        if (IjwfpsSodiumEntityBatch.useColorMultiplication()
                || !(consumer instanceof DirectBufferBuilderAccess direct)) {
            return false;
        }
        long ptr = direct.ijwfps$reserveRawDirect(count << 2, EntityVertex.FORMAT);
        if (ptr == 0L) {
            return false;
        }
        emitItemQuadsLoop(ptr, pose, quads, start, end, tintLayers, baseLight, overlay);
        return true;
    }

    private static void emitItemQuadsLoop(
            long ptr,
            PoseStack.Pose pose,
            List<BakedQuad> quads,
            int start,
            int end,
            int[] tintLayers,
            int baseLight,
            int overlay) {
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        boolean trusted = pose.trustedNormals;
        int[] quadNormals = CardinalNormalCache.syncQuadNormals(norm, trusted);
        long baseOvLg = SodiumEntityCuboidBatchEmitter.pack2(overlay, baseLight);

        float m00 = mat.m00(), m01 = mat.m01(), m02 = mat.m02();
        float m10 = mat.m10(), m11 = mat.m11(), m12 = mat.m12();
        float m20 = mat.m20(), m21 = mat.m21(), m22 = mat.m22();
        float m30 = mat.m30(), m31 = mat.m31(), m32 = mat.m32();
        TextureAtlasSprite lastSprite = null;

        for (int i = start; i < end; i++) {
            BakedQuad bq = quads.get(i);
            BakedQuad.MaterialInfo info = bq.materialInfo();
            int abgr = resolveItemColor(info, tintLayers);
            int emission = info.lightEmission();
            long ovLg = emission == 0
                    ? baseOvLg
                    : SodiumEntityCuboidBatchEmitter.pack2(
                            overlay, LightCoordsUtil.lightCoordsWithEmission(baseLight, emission));
            int packedNorm = resolveQuadNormal(bq, quadNormals, norm, trusted);
            ptr = writeQuadHoisted(
                    ptr, bq, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, abgr, ovLg, packedNorm);
            TextureAtlasSprite sprite = info.sprite();
            if (sprite != null && sprite != lastSprite) {
                lastSprite = sprite;
                markSpriteActiveDedup(sprite);
            }
        }
    }

    private static int resolveItemColor(BakedQuad.MaterialInfo info, int[] tintLayers) {
        if (info.isTinted()) {
            int tintIdx = info.tintIndex();
            if (tintIdx >= 0 && tintIdx < tintLayers.length) {
                return ColorARGB.toABGR(tintLayers[tintIdx]);
            }
        }
        return -1;
    }

    private static int resolveQuadNormal(BakedQuad bq, int[] quadNormals, Matrix3f norm, boolean trusted) {
        BakedQuadView view = (BakedQuadView) (Object) bq;
        int ord = view.sodium$getNormalFace().ordinal();
        return ord < 6 ? quadNormals[ord] : MatrixHelper.transformNormal(norm, trusted, view.sodium$getFaceNormal());
    }

    /**
     * Emits all quads across all 6 cardinal directions plus unculled quads of a
     * {@link BlockStateModelPart} in a single direct reservation.
     */
    public static boolean tryEmitBlockPartDirect(
            BlockStateModelPart part,
            PoseStack.Pose pose,
            int baseLight,
            int overlay,
            int tintColor,
            int[] tintLayers,
            VertexConsumer consumer) {
        if (IjwfpsSodiumEntityBatch.useColorMultiplication()
                || !(consumer instanceof DirectBufferBuilderAccess direct)) {
            return false;
        }
        int totalQuads = part.getQuads(null).size();
        for (int d = 0; d < 6; d++) {
            totalQuads += part.getQuads(DIRECTIONS[d]).size();
        }
        if (totalQuads == 0) {
            return true;
        }
        long ptr = direct.ijwfps$reserveRawDirect(totalQuads << 2, EntityVertex.FORMAT);
        if (ptr == 0L) {
            return false;
        }
        emitBlockPartLoops(ptr, part, pose, baseLight, overlay, tintColor, tintLayers);
        return true;
    }

    private static void emitBlockPartLoops(
            long ptr,
            BlockStateModelPart part,
            PoseStack.Pose pose,
            int baseLight,
            int overlay,
            int tintColor,
            int[] tintLayers) {
        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        boolean trusted = pose.trustedNormals;
        int[] quadNormals = CardinalNormalCache.syncQuadNormals(norm, trusted);
        long baseOvLg = SodiumEntityCuboidBatchEmitter.pack2(overlay, baseLight);
        int defaultAbgr = ColorARGB.toABGR(tintColor);

        float m00 = mat.m00(), m01 = mat.m01(), m02 = mat.m02();
        float m10 = mat.m10(), m11 = mat.m11(), m12 = mat.m12();
        float m20 = mat.m20(), m21 = mat.m21(), m22 = mat.m22();
        float m30 = mat.m30(), m31 = mat.m31(), m32 = mat.m32();

        for (int d = 0; d < 7; d++) {
            List<BakedQuad> list = d < 6 ? part.getQuads(DIRECTIONS[d]) : part.getQuads(null);
            if (!list.isEmpty()) {
                ptr = emitBlockQuadList(
                        ptr,
                        list,
                        m00,
                        m01,
                        m02,
                        m10,
                        m11,
                        m12,
                        m20,
                        m21,
                        m22,
                        m30,
                        m31,
                        m32,
                        norm,
                        trusted,
                        quadNormals,
                        baseLight,
                        overlay,
                        baseOvLg,
                        tintColor,
                        defaultAbgr,
                        tintLayers);
            }
        }
    }

    private static long emitBlockQuadList(
            long ptr,
            List<BakedQuad> list,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m20,
            float m21,
            float m22,
            float m30,
            float m31,
            float m32,
            Matrix3f norm,
            boolean trusted,
            int[] quadNormals,
            int baseLight,
            int overlay,
            long baseOvLg,
            int tintColor,
            int defaultAbgr,
            int[] tintLayers) {
        TextureAtlasSprite lastSprite = null;
        for (int i = 0, n = list.size(); i < n; i++) {
            BakedQuad bq = list.get(i);
            BakedQuad.MaterialInfo info = bq.materialInfo();
            int tintIdx = info.tintIndex();
            int abgr = (tintIdx != -1 && tintIdx < tintLayers.length)
                    ? ColorARGB.toABGR(ARGB.multiply(tintColor, tintLayers[tintIdx]))
                    : defaultAbgr;
            int emission = info.lightEmission();
            long ovLg = emission == 0
                    ? baseOvLg
                    : SodiumEntityCuboidBatchEmitter.pack2(
                            overlay, LightCoordsUtil.lightCoordsWithEmission(baseLight, emission));
            int packedNorm = resolveQuadNormal(bq, quadNormals, norm, trusted);
            ptr = writeQuadHoisted(
                    ptr, bq, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, abgr, ovLg, packedNorm);
            TextureAtlasSprite sprite = info.sprite();
            if (sprite != null && sprite != lastSprite) {
                lastSprite = sprite;
                markSpriteActiveDedup(sprite);
            }
        }
        return ptr;
    }

    private static long writeQuadHoisted(
            long ptr,
            BakedQuad bq,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m20,
            float m21,
            float m22,
            float m30,
            float m31,
            float m32,
            int abgr,
            long ovLg,
            int normal) {
        writeVertex(
                ptr,
                bq.position0(),
                bq.packedUV0(),
                m00,
                m01,
                m02,
                m10,
                m11,
                m12,
                m20,
                m21,
                m22,
                m30,
                m31,
                m32,
                abgr,
                ovLg,
                normal);
        writeVertex(
                ptr + 36L,
                bq.position1(),
                bq.packedUV1(),
                m00,
                m01,
                m02,
                m10,
                m11,
                m12,
                m20,
                m21,
                m22,
                m30,
                m31,
                m32,
                abgr,
                ovLg,
                normal);
        writeVertex(
                ptr + 72L,
                bq.position2(),
                bq.packedUV2(),
                m00,
                m01,
                m02,
                m10,
                m11,
                m12,
                m20,
                m21,
                m22,
                m30,
                m31,
                m32,
                abgr,
                ovLg,
                normal);
        writeVertex(
                ptr + 108L,
                bq.position3(),
                bq.packedUV3(),
                m00,
                m01,
                m02,
                m10,
                m11,
                m12,
                m20,
                m21,
                m22,
                m30,
                m31,
                m32,
                abgr,
                ovLg,
                normal);
        return ptr + 144L;
    }

    private static void writeVertex(
            long ptr,
            Vector3fc pos,
            long packedUv,
            float m00,
            float m01,
            float m02,
            float m10,
            float m11,
            float m12,
            float m20,
            float m21,
            float m22,
            float m30,
            float m31,
            float m32,
            int abgr,
            long ovLg,
            int normal) {
        float x = pos.x();
        float y = pos.y();
        float z = pos.z();
        float ox = org.joml.Math.fma(m00, x, org.joml.Math.fma(m10, y, org.joml.Math.fma(m20, z, m30)));
        float oy = org.joml.Math.fma(m01, x, org.joml.Math.fma(m11, y, org.joml.Math.fma(m21, z, m31)));
        float oz = org.joml.Math.fma(m02, x, org.joml.Math.fma(m12, y, org.joml.Math.fma(m22, z, m32)));
        MemoryUtil.memPutLong(
                ptr, SodiumEntityCuboidBatchEmitter.pack2(Float.floatToRawIntBits(ox), Float.floatToRawIntBits(oy)));
        MemoryUtil.memPutLong(ptr + 8L, SodiumEntityCuboidBatchEmitter.pack2(Float.floatToRawIntBits(oz), abgr));
        MemoryUtil.memPutLong(
                ptr + 16L,
                SodiumEntityCuboidBatchEmitter.pack2(
                        Float.floatToRawIntBits(UVPair.unpackU(packedUv)),
                        Float.floatToRawIntBits(UVPair.unpackV(packedUv))));
        MemoryUtil.memPutLong(ptr + 24L, ovLg);
        MemoryUtil.memPutInt(ptr + 32L, normal);
    }
}
