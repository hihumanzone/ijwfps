package com.ijwfps.mixin.render;

import com.ijwfps.core.render.IjwfpsBakedSheetGlyphAccess;
import com.ijwfps.core.render.IjwfpsFastGlyphRenderBridge;
import com.ijwfps.core.render.IjwfpsMutableGlyph;
import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces per-glyph {@code BakedSheetGlyph$GlyphInstance} record allocations inside active render
 * frames with bounded pooled {@link IjwfpsMutableGlyph} carriers ({@code V3-B6}).
 */
@Mixin(BakedSheetGlyph.class)
public abstract class BakedSheetGlyphPoolMixin implements IjwfpsBakedSheetGlyphAccess {
    @Shadow
    @Final
    private GlyphInfo info;

    @Shadow
    @Final
    private GlyphRenderTypes renderTypes;

    @Shadow
    @Final
    private GpuTextureView textureView;

    @Shadow
    @Final
    private float left;

    @Shadow
    @Final
    private float right;

    @Shadow
    @Final
    private float up;

    @Shadow
    @Final
    private float down;

    @Shadow
    private float shearTop() {
        return 0.0F;
    }

    @Shadow
    private float shearBottom() {
        return 0.0F;
    }

    @Shadow
    private static float extraThickness(boolean bold) {
        return 0.0F;
    }

    @Shadow
    private void render(
            boolean italic,
            float x,
            float y,
            float z,
            Matrix4fc pose,
            VertexConsumer builder,
            int color,
            boolean bold,
            int packedLightCoords) {}

    /**
     * @author IJWFPS
     * @reason Use bounded frame-pooled mutable glyph carriers within renderFrame scope ({@code V3-B6}).
     */
    @Overwrite
    public TextRenderable.Styled createGlyph(
            float x, float y, int color, int shadowColor, Style style, float boldOffset, float shadowOffset) {
        IjwfpsMutableGlyph pooled = IjwfpsRenderFrameArena.acquireGlyphOrNull();
        if (pooled != null) {
            return pooled.set(x, y, color, shadowColor, this, style, boldOffset, shadowOffset);
        }
        return new BakedSheetGlyph.GlyphInstance(x, y, color, shadowColor, (BakedSheetGlyph) (Object) this, style, boldOffset, shadowOffset);
    }

    @Override
    public float ijwfps$glyphLeft(float x, Style style) {
        return x + this.left + (style.isItalic() ? Math.min(this.shearTop(), this.shearBottom()) : 0.0F) - extraThickness(style.isBold());
    }

    @Override
    public float ijwfps$glyphTop(float y, Style style) {
        return y + this.up - extraThickness(style.isBold());
    }

    @Override
    public float ijwfps$glyphRight(float x, int shadowColor, float shadowOffset, Style style) {
        return x
                + this.right
                + (shadowColor != 0 ? shadowOffset : 0.0F)
                + (style.isItalic() ? Math.max(this.shearTop(), this.shearBottom()) : 0.0F)
                + extraThickness(style.isBold());
    }

    @Override
    public float ijwfps$glyphBottom(float y, int shadowColor, float shadowOffset, Style style) {
        return y + this.down + (shadowColor != 0 ? shadowOffset : 0.0F) + extraThickness(style.isBold());
    }

    @Override
    public float ijwfps$glyphActiveRight(float x, Style style) {
        return x + this.info.getAdvance(style.isBold());
    }

    @Override
    public void ijwfps$renderMutableChar(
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
            boolean flat) {
        if (this instanceof IjwfpsFastGlyphRenderBridge fast) {
            fast.ijwfps$renderCharUnpacked(
                    x, y, color, shadowColor, style, boldOffset, shadowOffset, pose, buffer, packedLightCoords, flat);
            return;
        }
        boolean italic = style.isItalic();
        boolean bold = style.isBold();
        float zFighter = flat ? 0.0F : 0.001F;
        float depth;
        if (shadowColor != 0) {
            this.render(italic, x + shadowOffset, y + shadowOffset, 0.0F, pose, buffer, shadowColor, bold, packedLightCoords);
            if (bold) {
                this.render(
                        italic,
                        x + boldOffset + shadowOffset,
                        y + shadowOffset,
                        zFighter,
                        pose,
                        buffer,
                        shadowColor,
                        true,
                        packedLightCoords);
            }
            depth = flat ? 0.0F : 0.03F;
        } else {
            depth = 0.0F;
        }
        this.render(italic, x, y, depth, pose, buffer, color, bold, packedLightCoords);
        if (bold) {
            this.render(italic, x + boldOffset, y, depth + zFighter, pose, buffer, color, true, packedLightCoords);
        }
    }

    @Override
    public RenderType ijwfps$renderType(Font.DisplayMode displayMode) {
        return this.renderTypes.select(displayMode);
    }

    @Override
    public GpuTextureView ijwfps$textureView() {
        return this.textureView;
    }

    @Override
    public GuiPipeline ijwfps$guiPipeline() {
        return this.renderTypes.guiPipeline();
    }
}
