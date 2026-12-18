package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.render.DirectBufferBuilderAccess;
import com.ijwfps.core.render.IjwfpsSodiumEntityBatch;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.client.render.immediate.model.EntityRenderer;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code MemoryStack.stackPush()} ({@code ThreadLocalMap.getEntry()} -> 10.7% Render CPU
 * in {@code villager_entities}) inside Sodium's {@link EntityRenderer#renderCuboid} and writes directly
 * into {@code ByteBufferBuilder} when targeting raw {@code BufferBuilder} with {@code EntityVertex.FORMAT}.
 */
@Mixin(value = EntityRenderer.class, remap = false)
public abstract class SodiumEntityRendererFastMixin {
    @Shadow
    private static void prepareVertices(PoseStack.Pose matrices, ModelCuboid cuboid, int color) {}

    @Shadow
    private static void prepareNormalsIfChanged(PoseStack.Pose matrices) {}

    @Shadow
    private static int emitQuads(long buffer, ModelCuboid cuboid, int overlay, int light) {
        return 0;
    }

    static {
        IjwfpsSodiumEntityBatch.register((ptr, pose, cuboids, count, abgrColor, overlay, light) -> {
            prepareNormalsIfChanged(pose);
            for (int i = 0; i < count; i++) {
                ModelCuboid cuboid = cuboids[i];
                if (cuboid != null) {
                    prepareVertices(pose, cuboid, abgrColor);
                    int written = emitQuads(ptr, cuboid, overlay, light);
                    ptr += (long) written * 36L;
                }
            }
        });
    }

    /**
     * @author IJWFPS
     * @reason Direct ByteBufferBuilder batch reservation when format matches, else cached Render-thread MemoryStack.
     */
    @Overwrite
    public static void renderCuboid(
            PoseStack.Pose matrices,
            VertexBufferWriter writer,
            ModelCuboid cuboid,
            int light,
            int overlay,
            int color) {
        if (writer instanceof DirectBufferBuilderAccess direct) {
            int faceVertexCount = 0;
            for (int f = 0; f < 6; f++) {
                if (cuboid.shouldDrawFace(f)) {
                    faceVertexCount += 4;
                }
            }
            if (faceVertexCount == 0) {
                return;
            }
            prepareVertices(matrices, cuboid, color);
            prepareNormalsIfChanged(matrices);
            long directPtr = direct.ijwfps$reserveRawDirect(faceVertexCount, EntityVertex.FORMAT);
            if (directPtr != 0L) {
                emitQuads(directPtr, cuboid, overlay, light);
                return;
            }
        } else {
            prepareVertices(matrices, cuboid, color);
            prepareNormalsIfChanged(matrices);
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long vertexBuffer = stack.nmalloc(64, 864);
            int vertexCount = emitQuads(vertexBuffer, cuboid, overlay, light);
            if (vertexCount > 0) {
                writer.sodium$push(stack, vertexBuffer, vertexCount, EntityVertex.FORMAT);
            }
        } finally {
            stack.setPointer(sp);
        }
    }
}
