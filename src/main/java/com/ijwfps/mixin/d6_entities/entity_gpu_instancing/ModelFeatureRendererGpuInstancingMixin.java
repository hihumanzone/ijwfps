package com.ijwfps.mixin.d6_entities.entity_gpu_instancing;

import com.ijwfps.engine.entity.EntityGpuInstancer;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes eligible batched entity model submits inside {@link ModelFeatureRenderer#buildGroup}
 * through {@link EntityGpuInstancer} while forwarding non-eligible, overlaid, or low-count submits
 * to vanilla {@code prepareModel} ({@code V5-RFC-015}).
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 1100)
public abstract class ModelFeatureRendererGpuInstancingMixin
        extends RenderTypeFeatureRenderer<ModelFeatureRenderer.Submit<?>> {
    @Shadow
    @Final
    private PoseStack poseStack;

    @Shadow
    private <S> void prepareModel(ModelFeatureRenderer.Submit<S> submit) {}

    @Inject(method = "buildGroup", at = @At("HEAD"), cancellable = true)
    private void ijwfps$batchInstancedModels(
            FeatureFrameContext ctx, List<ModelFeatureRenderer.Submit<?>> submits, CallbackInfo ci) {
        int groupIndex = this.groups.size();
        if (EntityGpuInstancer.processGroup(groupIndex, this.poseStack, submits, this::prepareModel)) {
            ci.cancel();
        }
    }
}
