package com.ijwfps.core.render;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.IjwfpsSodiumEntityBatch;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

/**
 * Hoisted-matrix, single-reserve multi-quad {@link EntityVertex} batch emitter for Sodium-backed
 * {@code ItemFeatureRenderer} and {@code BlockModelFeatureRenderer}.
 *
 * <p>Hoists all 12 affine pose matrix components, caches transformed cardinal face normals via
 * 3-axis evaluation + {@link NormI8#flipPacked}, deduplicates {@link SpriteUtil#markSpriteActive}
 * across consecutive same-sprite quads, and reserves all {@code quadCount * 4} vertices in one
 * direct {@code ByteBufferBuilder} reservation.
 */
public final class SodiumMultiQuadBatchEmitter {
    private static final int NORM_POS_X = NormI8.pack(1.0F, 0.0F, 0.0F);
    private static final int NORM_NEG_X = NormI8.pack(-1.0F, 0.0F, 0.0F);
    private static final int NORM_POS_Y = NormI8.pack(0.0F, 1.0F, 0.0F);
    private static final int NORM_NEG_Y = NormI8.pack(0.0F, -1.0F, 0.0F);
    private static final int NORM_POS_Z = NormI8.pack(0.0F, 0.0F, 1.0F);
    private static final int NORM_NEG_Z = NormI8.pack(0.0F, 0.0F, -1.0F);

    private static final Direction[] DIRECTIONS = Direction.values();

    // Render-thread single-entry cache for repeated identical PoseStack.Pose normal matrices
    // (e.g. GUI item grids, rows of armor stands, walls of item frames).
    private static float cachedM00 = Float.NaN;
    private static float cachedM01;
    private static float cachedM02;
    private static float cachedM10;
    private static float cachedM11;
    private static float cachedM12;
    private static float cachedM20;
    private static float cachedM21;
    private static float cachedM22;
    private static boolean cachedTrusted;
    private static int cachedPosX;
    private static int cachedPosY;
    private static int cachedPosZ;
    private static int cachedMask;

    static {
        try {
            Class.forName(BakedModelEncoder.class.getName(), true, SodiumMultiQuadBatchEmitter.class.getClassLoader());
        } catch (Throwable ignored) {
        }
    }

    private SodiumMultiQuadBatchEmitter() {}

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

    private static void syncNormalCache(Matrix3f norm, boolean trusted) {
        if (trusted == cachedTrusted
                && norm.m00 == cachedM00
                && norm.m01 == cachedM01
                && norm.m02 == cachedM02
                && norm.m10 == cachedM10
                && norm.m11 == cachedM11
                && norm.m12 == cachedM12
                && norm.m20 == cachedM20
                && norm.m21 == cachedM21
                && norm.m22 == cachedM22) {
            return;
        }
        cachedM00 = norm.m00;
        cachedM01 = norm.m01;
        cachedM02 = norm.m02;
        cachedM10 = norm.m10;
        cachedM11 = norm.m11;
        cachedM12 = norm.m12;
        cachedM20 = norm.m20;
        cachedM21 = norm.m21;
        cachedM22 = norm.m22;
        cachedTrusted = trusted;
        cachedMask = 0;
    }

    private static int resolveNormalSlow(Matrix3f norm, boolean trusted, int rawNorm) {
        // Check +/-Z first because 2D extruded item sprites are predominantly Z-facing.
        if (rawNorm == NORM_POS_Z) {
            if ((cachedMask & 4) == 0) {
                cachedPosZ = transformAxis(norm.m20, norm.m21, norm.m22, trusted);
                cachedMask |= 4;
            }
            return cachedPosZ;
        }
        if (rawNorm == NORM_NEG_Z) {
            if ((cachedMask & 4) == 0) {
                cachedPosZ = transformAxis(norm.m20, norm.m21, norm.m22, trusted);
                cachedMask |= 4;
            }
            return NormI8.flipPacked(cachedPosZ);
        }
        if (rawNorm == NORM_POS_X) {
            if ((cachedMask & 1) == 0) {
                cachedPosX = transformAxis(norm.m00, norm.m01, norm.m02, trusted);
                cachedMask |= 1;
            }
            return cachedPosX;
        }
        if (rawNorm == NORM_NEG_X) {
            if ((cachedMask & 1) == 0) {
                cachedPosX = transformAxis(norm.m00, norm.m01, norm.m02, trusted);
                cachedMask |= 1;
            }
            return NormI8.flipPacked(cachedPosX);
        }
        if (rawNorm == NORM_POS_Y) {
            if ((cachedMask & 2) == 0) {
                cachedPosY = transformAxis(norm.m10, norm.m11, norm.m12, trusted);
                cachedMask |= 2;
            }
            return cachedPosY;
        }
        if (rawNorm == NORM_NEG_Y) {
            if ((cachedMask & 2) == 0) {
                cachedPosY = transformAxis(norm.m10, norm.m11, norm.m12, trusted);
                cachedMask |= 2;
            }
            return NormI8.flipPacked(cachedPosY);
        }
        return MatrixHelper.transformNormal(norm, trusted, rawNorm);
    }

    /**
     * Emits {@code quads[start..end)} in a single direct buffer reservation with hoisted pose and
     * lazily cached 3-axis normals.
     *
     * @return {@code true} if emitted directly, or {@code false} to let the caller run vanilla fallback.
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

        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        boolean trusted = pose.trustedNormals;
        syncNormalCache(norm, trusted);

        float m00 = mat.m00(), m01 = mat.m01(), m02 = mat.m02();
        float m10 = mat.m10(), m11 = mat.m11(), m12 = mat.m12();
        float m20 = mat.m20(), m21 = mat.m21(), m22 = mat.m22();
        float m30 = mat.m30(), m31 = mat.m31(), m32 = mat.m32();

        int lastRawNorm = 0;
        int lastPackedNorm = 0;
        boolean hasLastNorm = false;
        TextureAtlasSprite lastSprite = null;

        for (int i = start; i < end; i++) {
            BakedQuad bq = quads.get(i);
            BakedQuad.MaterialInfo info = bq.materialInfo();
            int color = -1;
            if (info.isTinted()) {
                int tintIdx = info.tintIndex();
                if (tintIdx >= 0 && tintIdx < tintLayers.length) {
                    color = tintLayers[tintIdx];
                }
            }
            int abgr = ColorARGB.toABGR(color);
            int emission = info.lightEmission();
            int light = emission == 0 ? baseLight : LightCoordsUtil.lightCoordsWithEmission(baseLight, emission);

            int rawNorm = ((BakedQuadView) (Object) bq).sodium$getFaceNormal();
            int packedNorm;
            if (hasLastNorm && rawNorm == lastRawNorm) {
                packedNorm = lastPackedNorm;
            } else {
                packedNorm = resolveNormalSlow(norm, trusted, rawNorm);
                lastRawNorm = rawNorm;
                lastPackedNorm = packedNorm;
                hasLastNorm = true;
            }

            ptr = writeQuadHoisted(
                    ptr,
                    bq,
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
                    overlay,
                    light,
                    packedNorm);

            TextureAtlasSprite sprite = info.sprite();
            if (sprite != null && sprite != lastSprite) {
                lastSprite = sprite;
                SpriteUtil.INSTANCE.markSpriteActive(sprite);
            }
        }
        return true;
    }

    /**
     * Emits all quads across all 6 cardinal directions plus unculled quads of a
     * {@link BlockStateModelPart} in a single direct reservation with hoisted pose and 3-axis
     * cardinal normal reuse.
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
        int totalQuads = 0;
        for (int d = 0; d < 6; d++) {
            totalQuads += part.getQuads(DIRECTIONS[d]).size();
        }
        List<BakedQuad> unculled = part.getQuads(null);
        totalQuads += unculled.size();
        if (totalQuads == 0) {
            return true;
        }
        long ptr = direct.ijwfps$reserveRawDirect(totalQuads << 2, EntityVertex.FORMAT);
        if (ptr == 0L) {
            return false;
        }

        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();
        boolean trusted = pose.trustedNormals;
        syncNormalCache(norm, trusted);

        float m00 = mat.m00(), m01 = mat.m01(), m02 = mat.m02();
        float m10 = mat.m10(), m11 = mat.m11(), m12 = mat.m12();
        float m20 = mat.m20(), m21 = mat.m21(), m22 = mat.m22();
        float m30 = mat.m30(), m31 = mat.m31(), m32 = mat.m32();

        int lastRawNorm = 0;
        int lastPackedNorm = 0;
        boolean hasLastNorm = false;
        int defaultAbgr = ColorARGB.toABGR(tintColor);
        TextureAtlasSprite lastSprite = null;

        for (int d = 0; d < 7; d++) {
            List<BakedQuad> list = d < 6 ? part.getQuads(DIRECTIONS[d]) : unculled;
            for (int i = 0, n = list.size(); i < n; i++) {
                BakedQuad bq = list.get(i);
                BakedQuad.MaterialInfo info = bq.materialInfo();
                int tintIdx = info.tintIndex();
                int abgr = (tintIdx != -1 && tintIdx < tintLayers.length)
                        ? ColorARGB.toABGR(ARGB.multiply(tintColor, tintLayers[tintIdx]))
                        : defaultAbgr;
                int emission = info.lightEmission();
                int light = emission == 0 ? baseLight : LightCoordsUtil.lightCoordsWithEmission(baseLight, emission);

                int rawNorm = ((BakedQuadView) (Object) bq).sodium$getFaceNormal();
                int packedNorm;
                if (hasLastNorm && rawNorm == lastRawNorm) {
                    packedNorm = lastPackedNorm;
                } else {
                    packedNorm = resolveNormalSlow(norm, trusted, rawNorm);
                    lastRawNorm = rawNorm;
                    lastPackedNorm = packedNorm;
                    hasLastNorm = true;
                }

                ptr = writeQuadHoisted(
                        ptr,
                        bq,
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
                        overlay,
                        light,
                        packedNorm);

                TextureAtlasSprite sprite = info.sprite();
                if (sprite != null && sprite != lastSprite) {
                    lastSprite = sprite;
                    SpriteUtil.INSTANCE.markSpriteActive(sprite);
                }
            }
        }
        return true;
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
            int overlay,
            int light,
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
                overlay,
                light,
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
                overlay,
                light,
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
                overlay,
                light,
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
                overlay,
                light,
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
            int overlay,
            int light,
            int normal) {
        float x = pos.x();
        float y = pos.y();
        float z = pos.z();
        EntityVertex.write(
                ptr,
                org.joml.Math.fma(m00, x, org.joml.Math.fma(m10, y, org.joml.Math.fma(m20, z, m30))),
                org.joml.Math.fma(m01, x, org.joml.Math.fma(m11, y, org.joml.Math.fma(m21, z, m31))),
                org.joml.Math.fma(m02, x, org.joml.Math.fma(m12, y, org.joml.Math.fma(m22, z, m32))),
                abgr,
                UVPair.unpackU(packedUv),
                UVPair.unpackV(packedUv),
                overlay,
                light,
                normal);
    }
}
