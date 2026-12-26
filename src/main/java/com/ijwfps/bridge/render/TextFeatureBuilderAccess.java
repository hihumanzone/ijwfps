package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Exposes {@code RenderTypeFeatureRenderer.getVertexBuilder(RenderType)} cleanly for
 * single-pass {@code TextFeatureRenderer} emission.
 */
public interface TextFeatureBuilderAccess {
    VertexConsumer ijwfps$getVertexBuilder(RenderType renderType);
}
