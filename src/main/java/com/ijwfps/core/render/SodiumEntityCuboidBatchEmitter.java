package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.nio.ByteOrder;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Hoisted-matrix, C2-inlined {@link ModelCuboid} batch emitter replacing Sodium's non-inlined
 * {@code EntityRenderer.prepareVertices} ({@code 396 B}) + {@code emitQuads} ({@code 183 B}) +
 * static 1-entry normal cache ({@code V5-RFC-013}).
 *
 * <p>Preserves exact 0-ULP IEEE-754 right-associative arithmetic matching Sodium's
 * {@code MatrixHelper.transformPositionX/Y/Z} and corner delta additions while hoisting
 * {@code m00..m32}, {@code packedOvLg}, and 4-slot L1d normals once per {@code ModelPart}.
 */
public final class SodiumEntityCuboidBatchEmitter {
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private static final long[] XY = new long[8];
    private static final long[] ZW = new long[8];

    private SodiumEntityCuboidBatchEmitter() {}

    public static long pack2(int first, int second) {
        if (LITTLE_ENDIAN) {
            return (first & 0xFFFFFFFFL) | ((second & 0xFFFFFFFFL) << 32);
        }
        return ((first & 0xFFFFFFFFL) << 32) | (second & 0xFFFFFFFFL);
    }

    /**
     * Emits all non-null cuboids of a {@code ModelPart} into {@code ptr} with 1 hoisted matrix load,
     * 1 hoisted {@code (overlay, light)} pack, and 1 4-slot L1d normal sync.
     */
    public static void emitAll(
            long ptr, PoseStack.Pose pose, ModelCuboid[] cuboids, int count, int abgrColor, int overlay, int light) {
        int[] normals = CardinalNormalCache.syncEntityNormals(pose.normal(), pose.trustedNormals);
        long packedOvLg = pack2(overlay, light);
        Matrix4f m = pose.pose();
        float m00 = m.m00(), m01 = m.m01(), m02 = m.m02();
        float m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
        float m20 = m.m20(), m21 = m.m21(), m22 = m.m22();
        float m30 = m.m30(), m31 = m.m31(), m32 = m.m32();

        long[] xy = XY;
        long[] zw = ZW;
        for (int i = 0; i < count; i++) {
            ModelCuboid c = cuboids[i];
            if (c != null) {
                prepareCornersExact(c, m00, m01, m02, m10, m11, m12, m20, m21, m22, m30, m31, m32, abgrColor, xy, zw);
                ptr = emitCuboidQuads(ptr, c, xy, zw, packedOvLg, normals);
            }
        }
    }

    /**
     * Computes all 8 transformed corners into {@code xy}/{@code zw} using exact 0-ULP
     * right-associative arithmetic identical to Sodium {@code EntityRenderer.prepareVertices}.
     * Kept strictly under 325 B bytecode for C2 inlining.
     */
    public static void prepareCornersExact(
            ModelCuboid c,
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
            int abgrColor,
            long[] xy,
            long[] zw) {
        float sx = c.sizeX, sy = c.sizeY, sz = c.sizeZ;
        float dx0 = m00 * sx, dy0 = m01 * sx, dz0 = m02 * sx;
        float dx1 = m10 * sy, dy1 = m11 * sy, dz1 = m12 * sy;
        float dx2 = m20 * sz, dy2 = m21 * sz, dz2 = m22 * sz;

        float ox = c.originX, oy = c.originY, oz = c.originZ;
        // Exact MatrixHelper.transformPositionX/Y/Z order: m0*x + (m1*y + (m2*z + m3))
        float x0 = m00 * ox + (m10 * oy + (m20 * oz + m30));
        float y0 = m01 * ox + (m11 * oy + (m21 * oz + m31));
        float z0 = m02 * ox + (m12 * oy + (m22 * oz + m32));
        packFacePair(0, x0, y0, z0, dx2, dy2, dz2, abgrColor, xy, zw);

        float x1 = x0 + dx0, y1 = y0 + dy0, z1 = z0 + dz0;
        packFacePair(1, x1, y1, z1, dx2, dy2, dz2, abgrColor, xy, zw);
        packFacePair(2, x1 + dx1, y1 + dy1, z1 + dz1, dx2, dy2, dz2, abgrColor, xy, zw);
        packFacePair(3, x0 + dx1, y0 + dy1, z0 + dz1, dx2, dy2, dz2, abgrColor, xy, zw);
    }

    private static void packFacePair(
            int idx, float x, float y, float z, float dx2, float dy2, float dz2, int abgrColor, long[] xy, long[] zw) {
        xy[idx] = pack2(Float.floatToRawIntBits(x), Float.floatToRawIntBits(y));
        zw[idx] = pack2(Float.floatToRawIntBits(z), abgrColor);
        int back = idx + 4;
        xy[back] = pack2(Float.floatToRawIntBits(x + dx2), Float.floatToRawIntBits(y + dy2));
        zw[back] = pack2(Float.floatToRawIntBits(z + dz2), abgrColor);
    }

    /**
     * Emits all visible faces of {@code c} directly into {@code ptr} (5 stores per 36 B vertex).
     * Kept strictly under 200 B bytecode for C2 inlining.
     */
    public static long emitCuboidQuads(long ptr, ModelCuboid c, long[] xy, long[] zw, long packedOvLg, int[] normals) {
        int[] normIdx = c.normals;
        int[] posIdx = c.positions;
        long[] tex = c.textures;

        for (int face = 0; face < 6; face++) {
            if (!c.shouldDrawFace(face)) {
                continue;
            }
            int base = face << 2;
            int packedNorm = normals[normIdx[face]];
            writeVertex(ptr, posIdx[base], tex[base], xy, zw, packedOvLg, packedNorm);
            writeVertex(ptr + 36L, posIdx[base + 1], tex[base + 1], xy, zw, packedOvLg, packedNorm);
            writeVertex(ptr + 72L, posIdx[base + 2], tex[base + 2], xy, zw, packedOvLg, packedNorm);
            writeVertex(ptr + 108L, posIdx[base + 3], tex[base + 3], xy, zw, packedOvLg, packedNorm);
            ptr += 144L;
        }
        return ptr;
    }

    private static void writeVertex(
            long ptr, int vIdx, long packedUv, long[] xy, long[] zw, long packedOvLg, int packedNorm) {
        MemoryUtil.memPutLong(ptr, xy[vIdx]);
        MemoryUtil.memPutLong(ptr + 8L, zw[vIdx]);
        MemoryUtil.memPutLong(ptr + 16L, packedUv);
        MemoryUtil.memPutLong(ptr + 24L, packedOvLg);
        MemoryUtil.memPutInt(ptr + 32L, packedNorm);
    }
}
