package com.ijwfps.mixin.d6_entities.sodium_multi_quad_batch;

import com.ijwfps.core.render.SodiumMultiQuadBatchEmitter;
import com.ijwfps.engine.entity.EntityCacheLifecycle;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Batches contiguous same-{@link RenderType} quads inside {@link ItemFeatureRenderer#prepareMainSubmit}
 * into a single {@code getVertexBuilder} + single direct buffer reservation with hoisted pose
 * matrices and cached cardinal normals.
 */
@Mixin(ItemFeatureRenderer.class)
public abstract class ItemFeatureRendererBatchMixin extends RenderTypeFeatureRenderer<ItemFeatureRenderer.Submit> {
    @Shadow
    @Final
    private QuadInstance quadInstance;

    @Shadow
    private static int getLayerColorSafe(int[] tintLayers, BakedQuad.MaterialInfo materialInfo) {
        return -1;
    }

    @Inject(method = "buildGroup", at = @At("HEAD"))
    private void ijwfps$syncEntityFrameEpoch(
            FeatureFrameContext ctx, List<ItemFeatureRenderer.Submit> submits, CallbackInfo ci) {
        EntityCacheLifecycle.syncFrame(ctx);
    }

    @WrapMethod(method = "prepareMainSubmit")
    private void ijwfps$prepareMainSubmitBatched(ItemFeatureRenderer.Submit submit, Operation<Void> original) {
        ItemStackRenderState.FoilType foilType = submit.foilType();
        if (foilType == ItemStackRenderState.FoilType.SPECIAL) {
            original.call(submit);
            return;
        }
        List<BakedQuad> quads = submit.quads();
        int size = quads.size();
        if (size <= 1) {
            original.call(submit);
            return;
        }

        int light = submit.lightCoords();
        int overlay = submit.overlayCoords();
        PoseStack.Pose pose = submit.pose();
        int[] tintLayers = submit.tintLayers();
        boolean glint = foilType == ItemStackRenderState.FoilType.STANDARD;

        int runStart = 0;
        while (runStart < size) {
            BakedQuad.MaterialInfo firstInfo = quads.get(runStart).materialInfo();
            RenderType rt = glint ? firstInfo.itemGlintRenderType() : firstInfo.itemRenderType();
            int runEnd = runStart + 1;
            while (runEnd < size) {
                BakedQuad.MaterialInfo nextInfo = quads.get(runEnd).materialInfo();
                RenderType nextRt = glint ? nextInfo.itemGlintRenderType() : nextInfo.itemRenderType();
                if (nextRt != rt) {
                    break;
                }
                runEnd++;
            }

            VertexConsumer consumer = this.getVertexBuilder(rt);
            if (!SodiumMultiQuadBatchEmitter.tryEmitItemRunDirect(
                    consumer, pose, quads, runStart, runEnd, tintLayers, light, overlay)) {
                this.quadInstance.setLightCoords(light);
                this.quadInstance.setOverlayCoords(overlay);
                for (int i = runStart; i < runEnd; i++) {
                    BakedQuad q = quads.get(i);
                    this.quadInstance.setColor(getLayerColorSafe(tintLayers, q.materialInfo()));
                    consumer.putBakedQuad(pose, q, this.quadInstance);
                }
            }
            runStart = runEnd;
        }
    }
}
