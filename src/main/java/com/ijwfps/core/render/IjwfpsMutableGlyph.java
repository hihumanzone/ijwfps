package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4fc;

/**
 * Frame-scoped reusable {@link TextRenderable.Styled} carrier eliminating immutable
 * {@code BakedSheetGlyph$GlyphInstance} record churn during active frame rendering ({@code V3-B6}).
 */
public final class IjwfpsMutableGlyph implements TextRenderable.Styled {
    private float x;
    private float y;
    private int color;
    private int shadowColor;
    private IjwfpsBakedSheetGlyphAccess glyph;
    private Style style;
    private float boldOffset;
    private float shadowOffset;

    public IjwfpsMutableGlyph set(
            float x,
            float y,
            int color,
            int shadowColor,
            IjwfpsBakedSheetGlyphAccess glyph,
            Style style,
            float boldOffset,
            float shadowOffset) {
        this.x = x;
        this.y = y;
        this.color = color;
        this.shadowColor = shadowColor;
        this.glyph = glyph;
        this.style = style;
        this.boldOffset = boldOffset;
        this.shadowOffset = shadowOffset;
        return this;
    }

    public void clearRefs() {
        this.glyph = null;
        this.style = null;
    }

    @Override
    public float left() {
        return this.glyph.ijwfps$glyphLeft(this.x, this.style);
    }

    @Override
    public float top() {
        return this.glyph.ijwfps$glyphTop(this.y, this.style);
    }

    @Override
    public float right() {
        return this.glyph.ijwfps$glyphRight(this.x, this.shadowColor, this.shadowOffset, this.style);
    }

    @Override
    public float activeRight() {
        return this.glyph.ijwfps$glyphActiveRight(this.x, this.style);
    }

    @Override
    public float bottom() {
        return this.glyph.ijwfps$glyphBottom(this.y, this.shadowColor, this.shadowOffset, this.style);
    }

    @Override
    public void render(Matrix4fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat) {
        this.glyph.ijwfps$renderMutableChar(
                this.x,
                this.y,
                this.color,
                this.shadowColor,
                this.style,
                this.boldOffset,
                this.shadowOffset,
                pose,
                buffer,
                packedLightCoords,
                flat);
    }

    @Override
    public RenderType renderType(Font.DisplayMode displayMode) {
        return this.glyph.ijwfps$renderType(displayMode);
    }

    @Override
    public GpuTextureView textureView() {
        return this.glyph.ijwfps$textureView();
    }

    @Override
    public GuiPipeline guiPipeline() {
        return this.glyph.ijwfps$guiPipeline();
    }

    @Override
    public Style style() {
        return this.style;
    }
}
