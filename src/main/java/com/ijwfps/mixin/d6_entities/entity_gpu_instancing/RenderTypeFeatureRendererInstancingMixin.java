package com.ijwfps.mixin.d6_entities.entity_gpu_instancing;

import com.ijwfps.engine.entity.EntityGpuInstancer;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.oit.OitStage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coordinates {@link EntityGpuInstancer} group ordering, {@code RenderPass} instanced execution,
 * and per-frame cleanup across {@link RenderTypeFeatureRenderer} for {@link ModelFeatureRenderer}
 * ({@code V5-RFC-015}).
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class RenderTypeFeatureRendererInstancingMixin<Submit extends SubmitNode> {
    @Inject(method = "prepareGroup", at = @At("HEAD"))
    private void ijwfps$captureStrictlyOrdered(
            FeatureFrameContext ctx, List<Submit> submits, boolean strictlyOrdered, CallbackInfo ci) {
        if ((Object) this instanceof ModelFeatureRenderer) {
            EntityGpuInstancer.setCurrentGroupStrictlyOrdered(strictlyOrdered);
        }
    }

    @Inject(method = "executeGroup", at = @At("TAIL"))
    private void ijwfps$executeInstancedModels(
            FeatureFrameContext ctx,
            @Nullable OitStage oitStage,
            RenderPass renderPass,
            int groupIndex,
            List<Submit> submits,
            boolean strictlyOrdered,
            CallbackInfo ci) {
        if ((Object) this instanceof ModelFeatureRenderer) {
            EntityGpuInstancer.executeGroup(groupIndex, oitStage, renderPass);
        }
    }

    @Inject(method = "finishExecute", at = @At("TAIL"))
    private void ijwfps$finishInstancedModels(FeatureFrameContext ctx, CallbackInfo ci) {
        if ((Object) this instanceof ModelFeatureRenderer) {
            EntityGpuInstancer.finishExecute();
        }
    }
}
