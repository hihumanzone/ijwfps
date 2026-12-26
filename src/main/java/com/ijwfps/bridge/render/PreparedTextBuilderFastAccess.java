package com.ijwfps.bridge.render;

import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;

/**
 * Direct outline-pass ingestion hooks on {@code Font.PreparedTextBuilder}, eliminating
 * {@code Style.withColor}/{@code TextColor.fromRgb} allocations and discarded effect objects
 * during {@code Font.prepare8xTextOutline}.
 */
public interface PreparedTextBuilderFastAccess {
    void ijwfps$setCursor(float x, float y);

    void ijwfps$ensureGlyphCapacity(int minCapacity);

    boolean ijwfps$acceptOutlineChar(Style style, BakedGlyph glyph, int outlineColor);
}
