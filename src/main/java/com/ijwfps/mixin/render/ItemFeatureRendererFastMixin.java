package com.ijwfps.mixin.render;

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
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces enhanced-for list iterators in {@link ItemFeatureRenderer} with indexed loops and caches
 * the last {@link RenderType} -> {@link VertexConsumer} lookup across consecutive item quads.
 */
@Mixin(ItemFeatureRenderer.class)
public abstract class ItemFeatureRendererFastMixin extends RenderTypeFeatureRenderer<ItemFeatureRenderer.Submit> {
    @Shadow
    @Final
    private QuadInstance quadInstance;

    @Shadow
    private static PoseStack.Pose computeFoilDecalPose(ItemDisplayContext type, PoseStack.Pose pose) {
        return null;
    }

    @Shadow
    private static int getLayerColorSafe(int[] tintLayers, BakedQuad.MaterialInfo material) {
        return -1;
    }

    /**
     * @author IJWFPS
     * @reason Indexed iteration over submits avoiding iterator allocation.
     */
    @Overwrite
    protected void buildGroup(FeatureFrameContext context, List<ItemFeatureRenderer.Submit> submits) {
        for (int i = 0, n = submits.size(); i < n; i++) {
            ItemFeatureRenderer.Submit submit = submits.get(i);
            if (submit.outlineColor() != 0) {
                this.prepareOutlineSubmit(submit);
            } else {
                this.prepareMainSubmit(submit);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Indexed quad iteration and cached RenderType -> VertexConsumer lookup.
     */
    @Overwrite
    private void prepareMainSubmit(ItemFeatureRenderer.Submit submit) {
        this.quadInstance.setLightCoords(submit.lightCoords());
        this.quadInstance.setOverlayCoords(submit.overlayCoords());
        ItemStackRenderState.FoilType foilType = submit.foilType();
        PoseStack.Pose submitPose = submit.pose();
        PoseStack.Pose foilDecalPose = foilType == ItemStackRenderState.FoilType.SPECIAL
                ? computeFoilDecalPose(submit.displayContext(), submitPose)
                : null;
        int[] tintLayers = submit.tintLayers();
        List<BakedQuad> quads = submit.quads();
        RenderType lastRenderType = null;
        VertexConsumer lastVc = null;

        for (int i = 0, n = quads.size(); i < n; i++) {
            BakedQuad quad = quads.get(i);
            BakedQuad.MaterialInfo material = quad.materialInfo();
            RenderType renderType = switch (foilType) {
                case NONE -> material.itemRenderType();
                case STANDARD -> material.itemGlintRenderType();
                case SPECIAL -> material.itemGlintSpecialRenderType();
            };
            if (renderType != lastRenderType) {
                lastRenderType = renderType;
                lastVc = this.getVertexBuilder(renderType);
            }
            this.quadInstance.setColor(getLayerColorSafe(tintLayers, material));
            if (foilType == ItemStackRenderState.FoilType.SPECIAL) {
                lastVc.putBakedQuadWithGlint(submitPose, quad, this.quadInstance, foilDecalPose);
            } else {
                lastVc.putBakedQuad(submitPose, quad, this.quadInstance);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Indexed outline quad iteration and cached RenderType -> VertexConsumer lookup.
     */
    @Overwrite
    private void prepareOutlineSubmit(ItemFeatureRenderer.Submit submit) {
        List<BakedQuad> quads = submit.quads();
        int outlineColor = submit.outlineColor();
        PoseStack.Pose submitPose = submit.pose();
        RenderType lastRenderType = null;
        VertexConsumer lastVc = null;

        for (int i = 0, n = quads.size(); i < n; i++) {
            BakedQuad quad = quads.get(i);
            RenderType renderType = quad.materialInfo().itemRenderType().outline().orElse(null);
            if (renderType != null) {
                if (renderType != lastRenderType) {
                    lastRenderType = renderType;
                    lastVc = this.getVertexBuilder(renderType);
                }
                this.quadInstance.setColor(outlineColor);
                lastVc.putBakedQuad(submitPose, quad, this.quadInstance);
            }
        }
    }
}
