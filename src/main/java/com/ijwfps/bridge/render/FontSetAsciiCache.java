package com.ijwfps.bridge.render;

import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.jspecify.annotations.Nullable;

/**
 * Direct 256-entry ASCII cache bridge for {@code FontSet.Source}.
 */
public interface FontSetAsciiCache {
    void ijwfps$initAsciiCache(BakedGlyph[] cache);

    @Nullable
    BakedGlyph ijwfps$getAsciiCached(int codepoint);

    void ijwfps$putAsciiCached(int codepoint, BakedGlyph glyph);
}
