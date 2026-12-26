package com.ijwfps.core.render;

import com.ijwfps.bridge.render.FontFastAccess;
import com.ijwfps.bridge.render.FontSetAsciiCache;
import com.ijwfps.bridge.render.PreparedTextBuilderFastAccess;
import java.util.Arrays;
import java.util.function.BiFunction;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

/**
 * Single-pass helper for {@code Font.prepare8xTextOutline}, eliminating redundant character
 * decoding, {@code Style.withColor}/{@code TextColor.fromRgb}, and discarded underline/strikethrough
 * allocations for direct external callers of {@code prepare8xTextOutline}.
 */
public final class FontOutlineFastPath {
    private static final int[] OUTLINE_XO = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int[] OUTLINE_YO = {-1, 0, 1, -1, 1, -1, 0, 1};

    private static final Collector RENDER_COLLECTOR = new Collector();

    private FontOutlineFastPath() {}

    public static boolean populate8xOutline(
            FontFastAccess fontAccess,
            FormattedCharSequence str,
            float startX,
            float startY,
            int outlineColor,
            PreparedTextBuilderFastAccess out,
            BiFunction<Integer, Style, BakedGlyph> obfuscatedGlyphLookup) {
        if (!RenderThreadStack.isRenderThreadFast() || RENDER_COLLECTOR.inUse) {
            return false;
        }
        Collector c = RENDER_COLLECTOR;
        c.inUse = true;
        try {
            c.begin(fontAccess, startX);
            str.accept(c);
            if (c.sawObfuscated) {
                // Preserve exact vanilla 8-pass RNG progression for §k while still avoiding Style.withColor!
                float[] curX = new float[1];
                for (int pass = 0; pass < 8; pass++) {
                    int xo = OUTLINE_XO[pass];
                    int yo = OUTLINE_YO[pass];
                    curX[0] = startX;
                    str.accept((position, style, cp) -> {
                        boolean bold = style.isBold();
                        BakedGlyph glyph = obfuscatedGlyphLookup.apply(cp, style);
                        float sOff = glyph.info().getShadowOffset();
                        out.ijwfps$setCursor(curX[0] + xo * sOff, startY + yo * sOff);
                        curX[0] += glyph.info().getAdvance(bold);
                        return out.ijwfps$acceptOutlineChar(style, glyph, outlineColor);
                    });
                }
                return true;
            }
            int count = c.count;
            if (count > 0) {
                out.ijwfps$ensureGlyphCapacity(count * 8);
                BakedGlyph[] glyphs = c.glyphs;
                Style[] styles = c.styles;
                float[] xs = c.xs;
                float[] shadowOffsets = c.shadowOffsets;
                for (int pass = 0; pass < 8; pass++) {
                    int xo = OUTLINE_XO[pass];
                    int yo = OUTLINE_YO[pass];
                    for (int i = 0; i < count; i++) {
                        float sOff = shadowOffsets[i];
                        out.ijwfps$setCursor(xs[i] + xo * sOff, startY + yo * sOff);
                        out.ijwfps$acceptOutlineChar(styles[i], glyphs[i], outlineColor);
                    }
                }
            }
            return true;
        } finally {
            c.clearRefs();
            c.inUse = false;
        }
    }

    private static final class Collector implements FormattedCharSink {
        boolean inUse;
        BakedGlyph[] glyphs = new BakedGlyph[128];
        Style[] styles = new Style[128];
        float[] xs = new float[128];
        float[] shadowOffsets = new float[128];
        int count;
        boolean sawObfuscated;

        private FontFastAccess fontAccess;
        private FontDescription lastFontDesc;
        private GlyphSource lastSource;
        private float curX;

        void begin(FontFastAccess fontAccess, float startX) {
            this.fontAccess = fontAccess;
            this.lastFontDesc = null;
            this.lastSource = null;
            this.curX = startX;
            this.count = 0;
            this.sawObfuscated = false;
        }

        @Override
        public boolean accept(int position, Style style, int codepoint) {
            if (style.isObfuscated() && codepoint != 32) {
                this.sawObfuscated = true;
                return false;
            }
            FontDescription desc = style.getFont();
            GlyphSource source = this.lastSource;
            if (desc != this.lastFontDesc || source == null) {
                source = this.fontAccess.ijwfps$getGlyphSource(desc);
                this.lastFontDesc = desc;
                this.lastSource = source;
            }
            BakedGlyph glyph = null;
            if (source instanceof FontSetAsciiCache asciiCache) {
                glyph = asciiCache.ijwfps$getAsciiCached(codepoint);
            }
            if (glyph == null) {
                glyph = source.getGlyph(codepoint);
            }

            int idx = this.count;
            if (idx == this.glyphs.length) {
                int next = idx << 1;
                this.glyphs = Arrays.copyOf(this.glyphs, next);
                this.styles = Arrays.copyOf(this.styles, next);
                this.xs = Arrays.copyOf(this.xs, next);
                this.shadowOffsets = Arrays.copyOf(this.shadowOffsets, next);
            }
            this.glyphs[idx] = glyph;
            this.styles[idx] = style;
            this.xs[idx] = this.curX;
            this.shadowOffsets[idx] = glyph.info().getShadowOffset();
            this.count = idx + 1;
            this.curX += glyph.info().getAdvance(style.isBold());
            return true;
        }

        void clearRefs() {
            if (this.count > 0) {
                Arrays.fill(this.glyphs, 0, this.count, null);
                Arrays.fill(this.styles, 0, this.count, null);
                this.count = 0;
            }
            this.fontAccess = null;
            this.lastFontDesc = null;
            this.lastSource = null;
        }
    }
}
