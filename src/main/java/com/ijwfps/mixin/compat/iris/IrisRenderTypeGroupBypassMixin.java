package com.ijwfps.mixin.compat.iris;

import com.ijwfps.core.render.IjwfpsStagedBufferFast;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Redirects {@code RenderTypeFeatureRenderer$Group#getVertexBuilder}'s internal call to
 * {@link StagedVertexBuffer#getVertexBuilder} through {@link IjwfpsStagedBufferFast} so Iris's
 * {@code @WrapMethod} wrapper is completely skipped unless a shader pack is active.
 */
@Mixin(targets = "net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group")
public abstract class IrisRenderTypeGroupBypassMixin {
    @Redirect(
            method = "getVertexBuilder",
            at = @At(
                    value = "INVOKE",
                    target =
                            "Lnet/minecraft/client/renderer/StagedVertexBuffer;getVertexBuilder(Lnet/minecraft/client/renderer/StagedVertexBuffer$Draw;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer ijwfps$callFastBuilder(StagedVertexBuffer stagedBuffer, StagedVertexBuffer.Draw draw) {
        return ((IjwfpsStagedBufferFast) stagedBuffer).ijwfps$getVertexBuilderFast(draw);
    }
}
