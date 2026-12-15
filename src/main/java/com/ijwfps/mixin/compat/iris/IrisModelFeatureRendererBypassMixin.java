package com.ijwfps.mixin.compat.iris;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.irisshaders.iris.Iris;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Bypasses Iris's {@code iris$set} {@code @WrapMethod} on {@link ModelFeatureRenderer#prepareModel}
 * whenever no shader pack is active, avoiding {@code Object[]} and {@code DirectMethodHandle} allocations.
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 1100)
public abstract class IrisModelFeatureRendererBypassMixin
        extends RenderTypeFeatureRenderer<ModelFeatureRenderer.Submit<?>> {
    @Shadow
    @Final
    private PoseStack poseStack;

    @WrapMethod(method = "prepareModel")
    private <S> void ijwfps$fastPrepareModel(
            ModelFeatureRenderer.Submit<S> submit, Operation<Void> original) {
        if (!Iris.isPackInUseQuick()) {
            this.poseStack.last().set(submit.pose());
            VertexConsumer buffer = this.getVertexBuilder(submit.renderType());
            if (submit.sheetedDecalPose() != null) {
                buffer = new SheetedDecalTextureGenerator(buffer, submit.sheetedDecalPose(), 1.0F);
            } else if (submit.uvMapping() != null) {
                buffer = submit.uvMapping().wrap(buffer);
            }
            Model<? super S> model = submit.model();
            model.setupAnim(submit.state());
            model.renderToBuffer(
                    this.poseStack, buffer, submit.lightCoords(), submit.overlayCoords(), submit.tintedColor());
            return;
        }
        original.call(submit);
    }
}
