package com.ijwfps.mixin.d7_ui.text_outline_single_pass;

import com.ijwfps.bridge.render.PreparedTextBuilderFastAccess;
import com.mojang.blaze3d.font.GlyphInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Adds a direct outline-char ingestion method to {@code Font$PreparedTextBuilder} that overrides
 * text color without allocating {@code Style.withColor}/{@code TextColor.fromRgb} or discarded
 * underline/strikethrough effects, and allows pre-sizing the backing {@code glyphs} list.
 */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public abstract class PreparedTextBuilderFastMixin implements PreparedTextBuilderFastAccess {
    @Shadow
    private float x;

    @Shadow
    private float y;

    @Shadow
    @Final
    private List<TextRenderable.Styled> glyphs;

    @Shadow
    private void addGlyph(TextRenderable.Styled instance) {}

    @Shadow
    private int getShadowColor(Style style, int textColor) {
        return 0;
    }

    @Override
    public void ijwfps$setCursor(float x, float y) {
        this.x = x;
        this.y = y;
    }

    @Override
    public void ijwfps$ensureGlyphCapacity(int minCapacity) {
        if (this.glyphs instanceof ArrayList<TextRenderable.Styled> arrayList) {
            arrayList.ensureCapacity(minCapacity);
        }
    }

    @Override
    public boolean ijwfps$acceptOutlineChar(Style style, BakedGlyph glyph, int outlineColor) {
        GlyphInfo glyphInfo = glyph.info();
        boolean bold = style.isBold();
        int shadowColor = this.getShadowColor(style, outlineColor);
        float advance = glyphInfo.getAdvance(bold);
        float shadowOffset = glyphInfo.getShadowOffset();
        float boldOffset = bold ? glyphInfo.getBoldOffset() : 0.0F;
        TextRenderable.Styled instance =
                glyph.createGlyph(this.x, this.y, outlineColor, shadowColor, style, boldOffset, shadowOffset);
        if (instance != null) {
            this.addGlyph(instance);
        }
        this.x += advance;
        return true;
    }
}
