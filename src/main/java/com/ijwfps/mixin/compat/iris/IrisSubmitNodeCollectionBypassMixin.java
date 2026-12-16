package com.ijwfps.mixin.compat.iris;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.irisshaders.iris.Iris;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Bypasses Iris's {@code iris$changeRenderType} / {@code iris$changeRenderType2} {@code @WrapMethod}
 * wrappers on {@link SubmitNodeCollection} whenever no shader pack is active.
 */
@Mixin(value = SubmitNodeCollection.class, priority = 1100)
public abstract class IrisSubmitNodeCollectionBypassMixin {
    @Shadow
    @Final
    public SimpleFeatureRenderPhase waterMask;

    @Shadow
    @Final
    public FeatureRenderPhase<? super TranslucentSubmit> translucentModels;

    @Shadow
    @Final
    public SimpleFeatureRenderPhase solid;

    @Shadow
    @Final
    public SimpleFeatureRenderPhase outline;

    @Shadow
    @Final
    public SimpleFeatureRenderPhase translucentCustomGeometry;

    @Shadow
    private static @Nullable RenderType getOutlineRenderType(RenderType renderType) {
        return null;
    }

    @WrapMethod(method = "submitModel")
    private <S> void ijwfps$fastSubmitModel(
            Model<? super S> model,
            S state,
            PoseStack poseStack,
            RenderType renderType,
            int lightCoords,
            int overlayCoords,
            int tintedColor,
            @Nullable UvMapping uvMapping,
            int outlineColor,
            Operation<Void> original) {
        if (!Iris.isPackInUseQuick()) {
            PoseStack.Pose pose = IjwfpsRenderFrameArena.copyPosePooled(poseStack.last());
            if (!renderType.isOutline()) {
                ModelFeatureRenderer.Submit<S> submit = new ModelFeatureRenderer.Submit<>(
                        renderType, pose, model, state, lightCoords, overlayCoords, tintedColor, uvMapping, null);
                if (renderType == RenderTypes.waterMask()) {
                    this.waterMask.submit(submit);
                } else if (!renderType.forceSolidModelPhase() && renderType.hasBlending()) {
                    this.translucentModels.submit(submit);
                } else {
                    this.solid.submit(submit);
                }
            }
            if (outlineColor != 0) {
                RenderType outlineRenderType = getOutlineRenderType(renderType);
                if (outlineRenderType != null) {
                    this.outline.submit(new ModelFeatureRenderer.Submit<>(
                            outlineRenderType,
                            pose,
                            model,
                            state,
                            15728880,
                            OverlayTexture.NO_OVERLAY,
                            outlineColor,
                            uvMapping,
                            null));
                }
            }
            return;
        }
        original.call(model, state, poseStack, renderType, lightCoords, overlayCoords, tintedColor, uvMapping, outlineColor);
    }

    @WrapMethod(method = "submitCustomGeometry")
    private void ijwfps$fastSubmitCustomGeometry(
            PoseStack poseStack,
            RenderType renderType,
            SubmitNodeCollector.CustomGeometryRenderer customGeometryRenderer,
            Operation<Void> original) {
        if (!Iris.isPackInUseQuick()) {
            CustomFeatureRenderer.Submit submit = new CustomFeatureRenderer.Submit(
                    IjwfpsRenderFrameArena.copyPosePooled(poseStack.last()), renderType, customGeometryRenderer);
            if (renderType.isOutline()) {
                this.outline.submit(submit);
            } else if (renderType.hasBlending()) {
                this.translucentCustomGeometry.submit(submit);
            } else {
                this.solid.submit(submit);
            }
            return;
        }
        original.call(poseStack, renderType, customGeometryRenderer);
    }
}
