package com.ijwfps.mixin.d6_entities.vanilla_model_part_compile;

import com.ijwfps.bridge.render.BufferBuilderBatchWriter;
import com.ijwfps.mixin.d4_render.vanilla_vertex_math.PoseStackPoseAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates {@code Vector3f} heap allocations, hoists pose/normal matrices and quad-constant color/light/overlay
 * fields, and reserves the entire cube in a single {@code ByteBufferBuilder} batch when writing directly into vanilla
 * {@code BufferBuilder}.
 */
@Mixin(ModelPart.Cube.class)
public abstract class ModelPartCubeCompileFastMixin {
    @Unique
    private static final float WORLD_SCALE = 1.0F / 16.0F;

    @Shadow
    @Final
    public ModelPart.Polygon[] polygons;

    @Unique
    private int ijwfps$vertexCount = -1;

    /**
     * @author IJWFPS
     * @reason Eliminates {@code new Vector3f()}, hoists matrix coefficients, and writes entity cubes in one reserve batch.
     */
    @Overwrite
    public void compile(PoseStack.Pose pose, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
        ModelPart.Polygon[] polys = this.polygons;
        int polyCount = polys.length;
        if (polyCount == 0) {
            return;
        }

        Matrix4f poseMat = pose.pose();
        float m00 = poseMat.m00();
        float m01 = poseMat.m01();
        float m02 = poseMat.m02();
        float m10 = poseMat.m10();
        float m11 = poseMat.m11();
        float m12 = poseMat.m12();
        float m20 = poseMat.m20();
        float m21 = poseMat.m21();
        float m22 = poseMat.m22();
        float m30 = poseMat.m30();
        float m31 = poseMat.m31();
        float m32 = poseMat.m32();

        Matrix3f normMat = pose.normal();
        float n00 = normMat.m00;
        float n01 = normMat.m01;
        float n02 = normMat.m02;
        float n10 = normMat.m10;
        float n11 = normMat.m11;
        float n12 = normMat.m12;
        float n20 = normMat.m20;
        float n21 = normMat.m21;
        float n22 = normMat.m22;
        boolean trustedNormals = ((PoseStackPoseAccessor) (Object) pose).ijwfps$trustedNormals();

        if (BufferBuilderBatchWriter.IS_LITTLE_ENDIAN) {
            BufferBuilderBatchWriter batch = null;
            UvMapping uvMapping = null;
            if ((Object) buffer instanceof BufferBuilderBatchWriter direct) {
                batch = direct;
            } else if ((Object) buffer instanceof SpriteCoordinateExpander expander
                    && (Object) expander.delegate() instanceof BufferBuilderBatchWriter expanded) {
                batch = expanded;
                uvMapping = expander.mapping();
            }
            if (batch != null) {
                int totalVerts = this.ijwfps$getVertexCount(polys);
                long ptr = batch.ijwfps$reserveEntityBatch(totalVerts);
                if (ptr != 0L) {
                    int abgr = ARGB.toABGR(color);
                    long packedOvLg = (((long) packedLight) << 32) | (packedOverlay & 0xFFFFFFFFL);
                    for (int pIdx = 0; pIdx < polyCount; pIdx++) {
                        ModelPart.Polygon poly = polys[pIdx];
                        Vector3fc pNorm = poly.normal();
                        float rawNx = pNorm.x();
                        float rawNy = pNorm.y();
                        float rawNz = pNorm.z();
                        float nx = org.joml.Math.fma(n00, rawNx, org.joml.Math.fma(n10, rawNy, n20 * rawNz));
                        float ny = org.joml.Math.fma(n01, rawNx, org.joml.Math.fma(n11, rawNy, n21 * rawNz));
                        float nz = org.joml.Math.fma(n02, rawNx, org.joml.Math.fma(n12, rawNy, n22 * rawNz));
                        if (!trustedNormals) {
                            float scalar = org.joml.Math.invsqrt(
                                    org.joml.Math.fma(nx, nx, org.joml.Math.fma(ny, ny, nz * nz)));
                            nx *= scalar;
                            ny *= scalar;
                            nz *= scalar;
                        }
                        byte bnx = BufferBuilderBatchWriter.packNormalComponent(nx);
                        byte bny = BufferBuilderBatchWriter.packNormalComponent(ny);
                        byte bnz = BufferBuilderBatchWriter.packNormalComponent(nz);
                        short packedNormXY = (short) ((bnx & 0xFF) | ((bny & 0xFF) << 8));

                        ModelPart.Vertex[] verts = poly.vertices();
                        for (int vIdx = 0; vIdx < verts.length; vIdx++) {
                            ModelPart.Vertex v = verts[vIdx];
                            float vx = v.x() * WORLD_SCALE;
                            float vy = v.y() * WORLD_SCALE;
                            float vz = v.z() * WORLD_SCALE;
                            float tx = org.joml.Math.fma(
                                    m00, vx, org.joml.Math.fma(m10, vy, org.joml.Math.fma(m20, vz, m30)));
                            float ty = org.joml.Math.fma(
                                    m01, vx, org.joml.Math.fma(m11, vy, org.joml.Math.fma(m21, vz, m31)));
                            float tz = org.joml.Math.fma(
                                    m02, vx, org.joml.Math.fma(m12, vy, org.joml.Math.fma(m22, vz, m32)));
                            float texU = uvMapping != null ? uvMapping.getU(v.u()) : v.u();
                            float texV = uvMapping != null ? uvMapping.getV(v.v()) : v.v();

                            MemoryUtil.memPutFloat(ptr, tx);
                            MemoryUtil.memPutFloat(ptr + 4L, ty);
                            MemoryUtil.memPutFloat(ptr + 8L, tz);
                            MemoryUtil.memPutInt(ptr + 12L, abgr);
                            MemoryUtil.memPutFloat(ptr + 16L, texU);
                            MemoryUtil.memPutFloat(ptr + 20L, texV);
                            MemoryUtil.memPutLong(ptr + 24L, packedOvLg);
                            MemoryUtil.memPutShort(ptr + 32L, packedNormXY);
                            MemoryUtil.memPutByte(ptr + 34L, bnz);
                            ptr += 36L;
                        }
                    }
                    return;
                }
            }
        }

        for (int pIdx = 0; pIdx < polyCount; pIdx++) {
            ModelPart.Polygon poly = polys[pIdx];
            Vector3fc pNorm = poly.normal();
            float rawNx = pNorm.x();
            float rawNy = pNorm.y();
            float rawNz = pNorm.z();
            float nx = org.joml.Math.fma(n00, rawNx, org.joml.Math.fma(n10, rawNy, n20 * rawNz));
            float ny = org.joml.Math.fma(n01, rawNx, org.joml.Math.fma(n11, rawNy, n21 * rawNz));
            float nz = org.joml.Math.fma(n02, rawNx, org.joml.Math.fma(n12, rawNy, n22 * rawNz));
            if (!trustedNormals) {
                float scalar = org.joml.Math.invsqrt(org.joml.Math.fma(nx, nx, org.joml.Math.fma(ny, ny, nz * nz)));
                nx *= scalar;
                ny *= scalar;
                nz *= scalar;
            }
            ModelPart.Vertex[] verts = poly.vertices();
            for (int vIdx = 0; vIdx < verts.length; vIdx++) {
                ModelPart.Vertex v = verts[vIdx];
                float vx = v.x() * WORLD_SCALE;
                float vy = v.y() * WORLD_SCALE;
                float vz = v.z() * WORLD_SCALE;
                float tx = org.joml.Math.fma(m00, vx, org.joml.Math.fma(m10, vy, org.joml.Math.fma(m20, vz, m30)));
                float ty = org.joml.Math.fma(m01, vx, org.joml.Math.fma(m11, vy, org.joml.Math.fma(m21, vz, m31)));
                float tz = org.joml.Math.fma(m02, vx, org.joml.Math.fma(m12, vy, org.joml.Math.fma(m22, vz, m32)));
                buffer.addVertex(tx, ty, tz, color, v.u(), v.v(), packedOverlay, packedLight, nx, ny, nz);
            }
        }
    }

    @Unique
    private int ijwfps$getVertexCount(ModelPart.Polygon[] polys) {
        int count = this.ijwfps$vertexCount;
        if (count < 0) {
            int sum = 0;
            for (int i = 0; i < polys.length; i++) {
                sum += polys[i].vertices().length;
            }
            this.ijwfps$vertexCount = sum;
            return sum;
        }
        return count;
    }
}
