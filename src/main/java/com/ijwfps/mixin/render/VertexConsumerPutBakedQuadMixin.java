package com.ijwfps.mixin.render;

import com.ijwfps.core.render.BakedQuadScratch;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Eliminates the 5 per-quad {@link Vector3f} heap allocations inside {@link VertexConsumer#putBakedQuad}.
 * Automatically disabled when Sodium is loaded because Sodium replaces {@code BufferBuilder#putBakedQuad}.
 */
@Mixin(VertexConsumer.class)
public interface VertexConsumerPutBakedQuadMixin {
    /**
     * @author IJWFPS
     * @reason Reuse thread-local vectors and avoid per-quad Vector3f and CallbackInfo allocations.
     */
    @Overwrite
    default void putBakedQuad(PoseStack.Pose pose, BakedQuad quad, QuadInstance instance) {
        BakedQuadScratch scratch = BakedQuadScratch.THREAD_LOCAL.get();
        Vector3fc dir = quad.direction().getUnitVec3f();
        Matrix4f poseMat = pose.pose();
        Vector3f normal = pose.transformNormal(dir, scratch.normal);
        float nx = normal.x();
        float ny = normal.y();
        float nz = normal.z();

        int emission = quad.materialInfo().lightEmission();
        int overlay = instance.overlayCoords();
        int baseColor = instance.getColor();
        Vector3f posScratch = scratch.position;
        VertexConsumer self = (VertexConsumer) this;

        for (int i = 0; i < 4; i++) {
            Vector3fc localPos = quad.position(i);
            long packedUv = quad.packedUV(i);
            short brightness = instance.getBrightness(i);
            int color = ARGB.scaleRGB(baseColor, brightness);
            int light = instance.getLightCoordsWithEmission(i, emission);
            poseMat.transformPosition(localPos, posScratch);
            float u = UVPair.unpackU(packedUv);
            float v = UVPair.unpackV(packedUv);
            self.addVertex(
                    posScratch.x(),
                    posScratch.y(),
                    posScratch.z(),
                    color,
                    u,
                    v,
                    overlay,
                    light,
                    nx,
                    ny,
                    nz);
        }
    }
}
