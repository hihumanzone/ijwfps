package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4fc;

/**
 * Thin adapter exposing {@code BakedSheetGlyph} geometry, render-type selection, and direct
 * 2D / hoisted-matrix emission helpers cleanly across {@code ui.glyph_pose_scratch},
 * {@code ui.text_outline_single_pass}, and {@code compat.sodium.baked_glyph_fast}.
 */
public interface BakedSheetGlyphFastAccess {
    RenderType ijwfps$selectRenderType(Font.DisplayMode displayMode);

    float ijwfps$left();

    float ijwfps$right();

    float ijwfps$up();

    float ijwfps$down();

    float ijwfps$u0();

    float ijwfps$u1();

    float ijwfps$v0();

    float ijwfps$v1();

    float ijwfps$shearTop();

    float ijwfps$shearBottom();

    void ijwfps$renderChar2d(
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Matrix3x2fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat);

    void ijwfps$renderEffect2d(
            BakedSheetGlyph.EffectInstance effect,
            Matrix3x2fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat);

    void ijwfps$addPlainGlyph(
            VertexConsumer buffer,
            Matrix4fc pose,
            float x,
            float y,
            float z,
            float shearY0,
            float shearY1,
            float thick,
            int color,
            int packedLightCoords);

    void ijwfps$addPlainEffect(
            VertexConsumer buffer,
            Matrix4fc pose,
            float x0,
            float y0,
            float x1,
            float y1,
            float offset,
            float z,
            int color,
            int packedLightCoords);
}
