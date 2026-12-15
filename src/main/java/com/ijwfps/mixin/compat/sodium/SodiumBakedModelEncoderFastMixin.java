package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.render.DirectBufferBuilderAccess;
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
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code MemoryStack.stackPush()} ({@code ThreadLocalMap.getEntry()}) in Sodium's
 * {@link BakedModelEncoder#writeQuadVertices} and writes directly into raw {@code BufferBuilder}
 * batches when {@code EntityVertex.FORMAT} matches.
 */
@Mixin(value = BakedModelEncoder.class, remap = false)
public abstract class SodiumBakedModelEncoderFastMixin {
    @Shadow
    @Final
    private static boolean USE_COLOR_MULTIPLICATION;

    /**
     * @author IJWFPS
     * @reason Direct BufferBuilder reservation on format match, else cached Render-thread MemoryStack.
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

    private static void ijwfps$emitQuad(
            long ptr, PoseStack.Pose matrices, BakedQuadView quad, QuadInstance instance) {
        Matrix3f matNormal = matrices.normal();
        Matrix4f matPosition = matrices.pose();
        boolean trustedNormals = matrices.trustedNormals;
        int overlay = instance.overlayCoords();
        int emission = quad.sodium$getLightEmission();
        int baseColor = instance.getColor();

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
                    ptr, xt, yt, zt, newColor, quad.sodium$getTexU(i), quad.sodium$getTexV(i), overlay, newLight, normal);
            ptr += 36L;
        }
    }
}
