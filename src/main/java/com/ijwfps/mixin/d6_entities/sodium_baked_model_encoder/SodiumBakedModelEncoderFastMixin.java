package com.ijwfps.mixin.d6_entities.sodium_baked_model_encoder;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.IjwfpsSodiumEntityBatch;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.util.ColorMixer;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates {@code MemoryStack.stackPush()} in Sodium's {@link BakedModelEncoder#writeQuadVertices},
 * writes directly into raw {@code BufferBuilder} batches on format match, and hoists invariant
 * color/normal computations when the quad is a standard Minecraft {@link BakedQuad} record.
 */
@Mixin(value = BakedModelEncoder.class, remap = false)
public abstract class SodiumBakedModelEncoderFastMixin {
    @Shadow
    @Final
    private static boolean USE_COLOR_MULTIPLICATION;

    static {
        IjwfpsSodiumEntityBatch.setUseColorMultiplication(USE_COLOR_MULTIPLICATION);
    }

    /**
     * @author IJWFPS
     * @reason Direct BufferBuilder reservation + hoisted BakedQuad fast path without per-vertex switch dispatch.
     */
    @Overwrite
    public static void writeQuadVertices(
            VertexBufferWriter writer, PoseStack.Pose matrices, BakedQuadView quad, QuadInstance instance) {
        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(4, EntityVertex.FORMAT);
            if (directPtr != 0L) {
                ijwfps$emitQuad(directPtr, matrices, quad, instance);
                return;
            }
        }
        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long buffer = stack.nmalloc(16, 144);
            ijwfps$emitQuad(buffer, matrices, quad, instance);
            writer.sodium$push(stack, buffer, 4, EntityVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    @Unique
    private static void ijwfps$emitQuad(long ptr, PoseStack.Pose matrices, BakedQuadView quad, QuadInstance instance) {
        Matrix3f matNormal = matrices.normal();
        Matrix4f matPosition = matrices.pose();
        boolean trustedNormals = matrices.trustedNormals;
        int overlay = instance.overlayCoords();
        int baseColor = instance.getColor();

        if (!USE_COLOR_MULTIPLICATION && (Object) quad instanceof BakedQuad bq) {
            int emission = bq.materialInfo().lightEmission();
            int abgr = ColorARGB.toABGR(baseColor);
            int normal = MatrixHelper.transformNormal(matNormal, trustedNormals, quad.sodium$getFaceNormal());
            ijwfps$writeBakedVertex(
                    ptr,
                    matPosition,
                    bq.position0(),
                    bq.packedUV0(),
                    abgr,
                    overlay,
                    instance.getLightCoordsWithEmission(0, emission),
                    normal);
            ijwfps$writeBakedVertex(
                    ptr + 36L,
                    matPosition,
                    bq.position1(),
                    bq.packedUV1(),
                    abgr,
                    overlay,
                    instance.getLightCoordsWithEmission(1, emission),
                    normal);
            ijwfps$writeBakedVertex(
                    ptr + 72L,
                    matPosition,
                    bq.position2(),
                    bq.packedUV2(),
                    abgr,
                    overlay,
                    instance.getLightCoordsWithEmission(2, emission),
                    normal);
            ijwfps$writeBakedVertex(
                    ptr + 108L,
                    matPosition,
                    bq.position3(),
                    bq.packedUV3(),
                    abgr,
                    overlay,
                    instance.getLightCoordsWithEmission(3, emission),
                    normal);
            return;
        }

        int emission = quad.sodium$getLightEmission();
        for (int i = 0; i < 4; i++) {
            float x = quad.sodium$getX(i);
            float y = quad.sodium$getY(i);
            float z = quad.sodium$getZ(i);
            int newLight = instance.getLightCoordsWithEmission(i, emission);
            int color = USE_COLOR_MULTIPLICATION
                    ? ColorMixer.mulComponentWise(baseColor, quad.sodium$getColor(i))
                    : baseColor;
            int newColor = ColorARGB.toABGR(color);
            int normal = MatrixHelper.transformNormal(matNormal, trustedNormals, quad.sodium$getAccurateNormal(i));
            float xt = MatrixHelper.transformPositionX(matPosition, x, y, z);
            float yt = MatrixHelper.transformPositionY(matPosition, x, y, z);
            float zt = MatrixHelper.transformPositionZ(matPosition, x, y, z);
            EntityVertex.write(
                    ptr,
                    xt,
                    yt,
                    zt,
                    newColor,
                    quad.sodium$getTexU(i),
                    quad.sodium$getTexV(i),
                    overlay,
                    newLight,
                    normal);
            ptr += 36L;
        }
    }

    @Unique
    private static void ijwfps$writeBakedVertex(
            long ptr,
            Matrix4f matPosition,
            Vector3fc pos,
            long packedUv,
            int abgr,
            int overlay,
            int light,
            int normal) {
        float x = pos.x();
        float y = pos.y();
        float z = pos.z();
        EntityVertex.write(
                ptr,
                MatrixHelper.transformPositionX(matPosition, x, y, z),
                MatrixHelper.transformPositionY(matPosition, x, y, z),
                MatrixHelper.transformPositionZ(matPosition, x, y, z),
                abgr,
                UVPair.unpackU(packedUv),
                UVPair.unpackV(packedUv),
                overlay,
                light,
                normal);
    }
}
