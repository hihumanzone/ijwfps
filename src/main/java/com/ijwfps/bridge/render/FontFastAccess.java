package com.ijwfps.bridge.render;

import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;

/**
 * Exposes {@code Font}'s provider lookup methods cleanly to single-pass text rendering.
 */
public interface FontFastAccess {
    GlyphSource ijwfps$getGlyphSource(FontDescription fontLocation);

    EffectGlyph ijwfps$getWhiteEffect();
}
