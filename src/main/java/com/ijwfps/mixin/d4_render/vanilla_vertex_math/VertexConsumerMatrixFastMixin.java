package com.ijwfps.mixin.d4_render.vanilla_vertex_math;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates transient {@code Vector3f} / {@code Vector2f} allocations in {@link VertexConsumer} default matrix/pose
 * helpers when Sodium is absent (Sodium provides its own replacement on {@code VertexConsumer}).
 */
@Mixin(VertexConsumer.class)
public interface VertexConsumerMatrixFastMixin {
    @Shadow
    VertexConsumer addVertex(float x, float y, float z);

    @Shadow
    VertexConsumer setNormal(float x, float y, float z);

    /**
     * @author IJWFPS
     * @reason Computes transformed position in scalar float locals matching {@code Vector3f.mulPosition(Matrix4fc)}.
     */
    @Overwrite
    default VertexConsumer addVertex(Matrix4fc pose, float x, float y, float z) {
        float tx = org.joml.Math.fma(
                pose.m00(), x, org.joml.Math.fma(pose.m10(), y, org.joml.Math.fma(pose.m20(), z, pose.m30())));
        float ty = org.joml.Math.fma(
                pose.m01(), x, org.joml.Math.fma(pose.m11(), y, org.joml.Math.fma(pose.m21(), z, pose.m31())));
        float tz = org.joml.Math.fma(
                pose.m02(), x, org.joml.Math.fma(pose.m12(), y, org.joml.Math.fma(pose.m22(), z, pose.m32())));
        return this.addVertex(tx, ty, tz);
    }

    /**
     * @author IJWFPS
     * @reason Computes 2D pose transformation without allocating {@code new Vector2f()}.
     */
    @Overwrite
    default VertexConsumer addVertexWith2DPose(Matrix3x2fc pose, float x, float y) {
        float tx = pose.m00() * x + pose.m10() * y + pose.m20();
        float ty = pose.m01() * x + pose.m11() * y + pose.m21();
        return this.addVertex(tx, ty, 0.0F);
    }

    /**
     * @author IJWFPS
     * @reason Computes transformed (and normalized if untrusted) normal without allocating {@code new Vector3f()}.
     */
    @Overwrite
    default VertexConsumer setNormal(PoseStack.Pose pose, float x, float y, float z) {
        Matrix3f normal = pose.normal();
        float nx = org.joml.Math.fma(normal.m00, x, org.joml.Math.fma(normal.m10, y, normal.m20 * z));
        float ny = org.joml.Math.fma(normal.m01, x, org.joml.Math.fma(normal.m11, y, normal.m21 * z));
        float nz = org.joml.Math.fma(normal.m02, x, org.joml.Math.fma(normal.m12, y, normal.m22 * z));
        if (!((PoseStackPoseAccessor) (Object) pose).ijwfps$trustedNormals()) {
            float scalar = org.joml.Math.invsqrt(org.joml.Math.fma(nx, nx, org.joml.Math.fma(ny, ny, nz * nz)));
            nx *= scalar;
            ny *= scalar;
            nz *= scalar;
        }
        return this.setNormal(nx, ny, nz);
    }
}
