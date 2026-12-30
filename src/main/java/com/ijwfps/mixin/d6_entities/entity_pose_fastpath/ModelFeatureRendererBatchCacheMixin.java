package com.ijwfps.mixin.d6_entities.entity_pose_fastpath;

import com.ijwfps.engine.entity.EntityCacheLifecycle;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches the active {@link VertexConsumer} across consecutive identical {@link RenderType} submits
 * inside {@link ModelFeatureRenderer#buildGroup} ({@code V5-RFC-013}), bypassing repeated
 * {@code Group.getVertexBuilder} lookups and Iris's per-call {@code skipExtension} ThreadLocal
 * writes ({@code 2.86%} Tier-H Render CPU) while running cleanly inside Iris's {@code prepareModel}
 * wrapper.
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 800)
public abstract class ModelFeatureRendererBatchCacheMixin {
    @Unique
    private @Nullable RenderType ijwfps$lastRenderType;

    @Unique
    private @Nullable VertexConsumer ijwfps$lastVertexConsumer;

    @Inject(method = "buildGroup", at = @At("HEAD"))
    private void ijwfps$resetBatchCacheHead(
            FeatureFrameContext ctx, List<ModelFeatureRenderer.Submit<?>> submits, CallbackInfo ci) {
        EntityCacheLifecycle.syncFrame(ctx);
        this.ijwfps$lastRenderType = null;
        this.ijwfps$lastVertexConsumer = null;
    }

    @Inject(method = "buildGroup", at = @At("RETURN"))
    private void ijwfps$resetBatchCacheReturn(
            FeatureFrameContext ctx, List<ModelFeatureRenderer.Submit<?>> submits, CallbackInfo ci) {
        this.ijwfps$lastRenderType = null;
        this.ijwfps$lastVertexConsumer = null;
    }

    @WrapOperation(
            method = "prepareModel",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer;getVertexBuilder(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer ijwfps$reuseConsecutiveVertexBuilder(
            ModelFeatureRenderer instance, RenderType renderType, Operation<VertexConsumer> original) {
        if (renderType == this.ijwfps$lastRenderType
                && this.ijwfps$lastVertexConsumer != null
                && renderType.canConsolidateConsecutiveGeometry()) {
            return this.ijwfps$lastVertexConsumer;
        }
        VertexConsumer vc = original.call(instance, renderType);
        this.ijwfps$lastRenderType = renderType;
        this.ijwfps$lastVertexConsumer = vc;
        return vc;
    }
}
