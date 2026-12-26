package com.ijwfps.mixin.d6_entities.sodium_multi_quad_batch;

import com.ijwfps.core.render.SodiumMultiQuadBatchEmitter;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.feature.BlockModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Emits all quads of a {@link BlockStateModelPart} in {@link BlockModelFeatureRenderer#putPartQuads}
 * using a single direct reservation, hoisted pose matrix, and 3-axis cardinal normal reuse, falling
 * back cleanly to vanilla on custom/wrapped {@link VertexConsumer}s (such as
 * {@code SheetedDecalTextureGenerator}).
 */
@Mixin(BlockModelFeatureRenderer.class)
public abstract class BlockModelFeatureRendererBatchMixin {
    @WrapMethod(method = "putPartQuads")
    private static void ijwfps$putPartQuadsBatched(
            BlockStateModelPart part,
            PoseStack.Pose pose,
            QuadInstance instance,
            int tintColor,
            int[] tintLayers,
            VertexConsumer builder,
            Operation<Void> original) {
        if (!SodiumMultiQuadBatchEmitter.tryEmitBlockPartDirect(
                part, pose, instance.getLightCoords(0), instance.overlayCoords(), tintColor, tintLayers, builder)) {
            original.call(part, pose, instance, tintColor, tintLayers, builder);
        }
    }
}
