package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;

/**
 * Bridge on {@code TextFeatureRenderer.GlyphRenderer} exposing pose, light, display mode, and
 * {@code TextFeatureRenderer.getVertexBuilder} without breaking ImmediatelyFast lookup caching.
 */
public interface GlyphRendererAccess {
    Matrix4f ijwfps$pose();

    int ijwfps$lightCoords();

    Font.DisplayMode ijwfps$displayMode();

    void ijwfps$setDisplayMode(Font.DisplayMode mode);

    VertexConsumer ijwfps$getVertexBuilder(RenderType renderType);
}
