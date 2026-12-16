package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4fc;

/**
 * Bridge implemented by {@code BakedSheetGlyphFastAccessMixin} for frame-pooled mutable glyph
 * instances ({@code V3-B6}).
 */
public interface IjwfpsBakedSheetGlyphAccess {
    float ijwfps$glyphLeft(float x, Style style);

    float ijwfps$glyphTop(float y, Style style);

    float ijwfps$glyphRight(float x, int shadowColor, float shadowOffset, Style style);

    float ijwfps$glyphBottom(float y, int shadowColor, float shadowOffset, Style style);

    float ijwfps$glyphActiveRight(float x, Style style);

    void ijwfps$renderMutableChar(
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Matrix4fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat);

    RenderType ijwfps$renderType(Font.DisplayMode displayMode);

    GpuTextureView ijwfps$textureView();

    GuiPipeline ijwfps$guiPipeline();
}
