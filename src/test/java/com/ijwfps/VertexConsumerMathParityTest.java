package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.bridge.render.BufferBuilderBatchWriter;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

final class VertexConsumerMathParityTest {
    @Test
    void entityBatchBinaryLayoutMatchesVanillaBufferBuilder() {
        try (ByteBufferBuilder bbb = new ByteBufferBuilder(256)) {
            BufferBuilder builder = new BufferBuilder(bbb, PrimitiveTopology.QUADS, DefaultVertexFormat.ENTITY);
            float tx = 1.25F, ty = -3.5F, tz = 7.75F;
            int color = 0x80336699;
            float u = 0.25F, v = 0.75F;
            int overlay = 0x000A_000B;
            int light = 0x00F0_00E0;
            float nx = -0.5F, ny = 0.7071F, nz = 0.5F;
            builder.addVertex(tx, ty, tz, color, u, v, overlay, light, nx, ny, nz);
            try (MeshData mesh = builder.buildOrThrow()) {
                ByteBuffer expected = mesh.vertexBuffer();
                assertEquals(36, expected.remaining());

                ByteBuffer actual = MemoryUtil.memAlloc(36).order(ByteOrder.LITTLE_ENDIAN);
                try {
                    long ptr = MemoryUtil.memAddress(actual);
                    int abgr = ARGB.toABGR(color);
                    long packedOvLg = (((long) light) << 32) | (overlay & 0xFFFFFFFFL);
                    byte bnx = BufferBuilderBatchWriter.packNormalComponent(nx);
                    byte bny = BufferBuilderBatchWriter.packNormalComponent(ny);
                    byte bnz = BufferBuilderBatchWriter.packNormalComponent(nz);
                    short packedNormXY = (short) ((bnx & 0xFF) | ((bny & 0xFF) << 8));

                    MemoryUtil.memPutFloat(ptr, tx);
                    MemoryUtil.memPutFloat(ptr + 4L, ty);
                    MemoryUtil.memPutFloat(ptr + 8L, tz);
                    MemoryUtil.memPutInt(ptr + 12L, abgr);
                    MemoryUtil.memPutFloat(ptr + 16L, u);
                    MemoryUtil.memPutFloat(ptr + 20L, v);
                    MemoryUtil.memPutLong(ptr + 24L, packedOvLg);
                    MemoryUtil.memPutShort(ptr + 32L, packedNormXY);
                    MemoryUtil.memPutByte(ptr + 34L, bnz);

                    for (int i = 0; i < 35; i++) {
                        assertEquals(expected.get(i), actual.get(i), "Mismatch at byte " + i);
                    }
                } finally {
                    MemoryUtil.memFree(actual);
                }
            }
        }
    }

    @Test
    void scalarVertexTransformsMatchJomlAndPoseStack() {
        Random rng = new Random(0x5EED_42L);
        Vector3f expectedPos = new Vector3f();
        Vector2f expected2d = new Vector2f();
        Vector3f expectedNormal = new Vector3f();

        for (int i = 0; i < 200; i++) {
            float x = (rng.nextFloat() - 0.5F) * 200.0F;
            float y = (rng.nextFloat() - 0.5F) * 200.0F;
            float z = (rng.nextFloat() - 0.5F) * 200.0F;

            PoseStack stack = new PoseStack();
            stack.translate(rng.nextFloat() * 10.0F, rng.nextFloat() * 10.0F, rng.nextFloat() * 10.0F);
            stack.rotateAround(
                    new org.joml.Quaternionf().rotationXYZ(rng.nextFloat(), rng.nextFloat(), rng.nextFloat()),
                    0.5F,
                    0.5F,
                    0.5F);
            stack.scale(0.5F + rng.nextFloat() * 2.0F, 0.7F + rng.nextFloat(), 0.3F + rng.nextFloat() * 3.0F);

            Matrix4f pose = stack.last().pose();
            pose.transformPosition(x, y, z, expectedPos);
            float tx = org.joml.Math.fma(
                    pose.m00(), x, org.joml.Math.fma(pose.m10(), y, org.joml.Math.fma(pose.m20(), z, pose.m30())));
            float ty = org.joml.Math.fma(
                    pose.m01(), x, org.joml.Math.fma(pose.m11(), y, org.joml.Math.fma(pose.m21(), z, pose.m31())));
            float tz = org.joml.Math.fma(
                    pose.m02(), x, org.joml.Math.fma(pose.m12(), y, org.joml.Math.fma(pose.m22(), z, pose.m32())));
            assertEquals(Float.floatToRawIntBits(expectedPos.x), Float.floatToRawIntBits(tx));
            assertEquals(Float.floatToRawIntBits(expectedPos.y), Float.floatToRawIntBits(ty));
            assertEquals(Float.floatToRawIntBits(expectedPos.z), Float.floatToRawIntBits(tz));

            Matrix3x2f m2d = new Matrix3x2f()
                    .translation((rng.nextFloat() - 0.5F) * 50.0F, (rng.nextFloat() - 0.5F) * 50.0F)
                    .rotate(rng.nextFloat() * 3.0F)
                    .scale(0.5F + rng.nextFloat() * 2.0F);
            m2d.transformPosition(x, y, expected2d);
            float x2 = m2d.m00() * x + m2d.m10() * y + m2d.m20();
            float y2 = m2d.m01() * x + m2d.m11() * y + m2d.m21();
            assertEquals(Float.floatToRawIntBits(expected2d.x), Float.floatToRawIntBits(x2));
            assertEquals(Float.floatToRawIntBits(expected2d.y), Float.floatToRawIntBits(y2));

            float nxIn = rng.nextFloat() * 2.0F - 1.0F;
            float nyIn = rng.nextFloat() * 2.0F - 1.0F;
            float nzIn = rng.nextFloat() * 2.0F - 1.0F;
            stack.last().transformNormal(nxIn, nyIn, nzIn, expectedNormal);
            Matrix3f normal = stack.last().normal();
            float nx = org.joml.Math.fma(normal.m00, nxIn, org.joml.Math.fma(normal.m10, nyIn, normal.m20 * nzIn));
            float ny = org.joml.Math.fma(normal.m01, nxIn, org.joml.Math.fma(normal.m11, nyIn, normal.m21 * nzIn));
            float nz = org.joml.Math.fma(normal.m02, nxIn, org.joml.Math.fma(normal.m12, nyIn, normal.m22 * nzIn));
            float scalar = org.joml.Math.invsqrt(org.joml.Math.fma(nx, nx, org.joml.Math.fma(ny, ny, nz * nz)));
            nx *= scalar;
            ny *= scalar;
            nz *= scalar;
            assertEquals(Float.floatToRawIntBits(expectedNormal.x), Float.floatToRawIntBits(nx));
            assertEquals(Float.floatToRawIntBits(expectedNormal.y), Float.floatToRawIntBits(ny));
            assertEquals(Float.floatToRawIntBits(expectedNormal.z), Float.floatToRawIntBits(nz));
        }
    }
}
