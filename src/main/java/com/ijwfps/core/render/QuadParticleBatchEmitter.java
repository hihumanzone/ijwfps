package com.ijwfps.core.render;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.QuadParticleStorageAccess;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Single-reserve flat particle quad emitter for {@code QuadParticleRenderState.buildLayer}.
 *
 * <p>Replaces the superseded 3.5.0 {@code renderRotatedQuad} overwrite (which was cancelled on
 * every call by Sodium's {@code @Inject(HEAD)}) by intercepting one level higher at
 * {@code buildLayer}, reserving all {@code count * 4} vertices in a single direct allocation,
 * caching the normalized rotated X/Y basis across identical camera-facing quaternions, and
 * emitting zero {@code MemoryStack}/{@code CallbackInfo}/lambda overhead.
 */
public final class QuadParticleBatchEmitter {
    private QuadParticleBatchEmitter() {}

    public static boolean tryEmitLayerDirect(QuadParticleStorageAccess storage, VertexConsumer consumer) {
        int count = storage.ijwfps$count();
        if (count == 0) {
            return true;
        }
        if (!DirectVertexFormats.PARTICLE_FORMAT_VALID || !(consumer instanceof DirectBufferBuilderAccess direct)) {
            return false;
        }
        long ptr = direct.ijwfps$reserveRawDirect(count << 2, DefaultVertexFormat.PARTICLE);
        if (ptr == 0L) {
            return false;
        }
        emitRawBatch(ptr, storage.ijwfps$floatValues(), storage.ijwfps$intValues(), count);
        return true;
    }

    public static void emitRawBatch(long ptr, float[] floats, int[] ints, int count) {
        float lastX = Float.NaN;
        float lastY = 0.0F;
        float lastZ = 0.0F;
        float lastW = 0.0F;
        float ux = 0.0F;
        float uy = 0.0F;
        float uz = 0.0F;
        float vx = 0.0F;
        float vy = 0.0F;
        float vz = 0.0F;

        for (int i = 0; i < count; i++) {
            int fi = i * 12;
            int ii = i << 1;
            float x = floats[fi];
            float y = floats[fi + 1];
            float z = floats[fi + 2];
            float xRot = floats[fi + 3];
            float yRot = floats[fi + 4];
            float zRot = floats[fi + 5];
            float wRot = floats[fi + 6];
            float scale = floats[fi + 7];
            float u0 = floats[fi + 8];
            float u1 = floats[fi + 9];
            float v0 = floats[fi + 10];
            float v1 = floats[fi + 11];
            int abgr = DirectVertexFormats.argbToAbgr(ints[ii]);
            int light = ints[ii + 1];

            if (xRot != lastX || yRot != lastY || zRot != lastZ || wRot != lastW) {
                lastX = xRot;
                lastY = yRot;
                lastZ = zRot;
                lastW = wRot;
                float xx = xRot * xRot;
                float yy = yRot * yRot;
                float zz = zRot * zRot;
                float ww = wRot * wRot;
                float xy = xRot * yRot;
                float xz = xRot * zRot;
                float yz = yRot * zRot;
                float wx = wRot * xRot;
                float wy = wRot * yRot;
                float wz = wRot * zRot;
                float invNorm = 1.0F / (xx + yy + zz + ww);
                ux = (ww + xx - yy - zz) * invNorm;
                uy = 2.0F * (xy + wz) * invNorm;
                uz = 2.0F * (xz - wy) * invNorm;
                vx = 2.0F * (xy - wz) * invNorm;
                vy = (ww - xx + yy - zz) * invNorm;
                vz = 2.0F * (yz + wx) * invNorm;
            }

            float ax = ux * scale;
            float ay = uy * scale;
            float az = uz * scale;
            float bx = vx * scale;
            float by = vy * scale;
            float bz = vz * scale;

            DirectVertexFormats.putParticleVertex(ptr, x + ax - bx, y + ay - by, z + az - bz, u1, v1, abgr, light);
            DirectVertexFormats.putParticleVertex(
                    ptr + 28L, x + ax + bx, y + ay + by, z + az + bz, u1, v0, abgr, light);
            DirectVertexFormats.putParticleVertex(
                    ptr + 56L, x - ax + bx, y - ay + by, z - az + bz, u0, v0, abgr, light);
            DirectVertexFormats.putParticleVertex(
                    ptr + 84L, x - ax - bx, y - ay - by, z - az - bz, u0, v1, abgr, light);
            ptr += 112L;
        }
    }
}
