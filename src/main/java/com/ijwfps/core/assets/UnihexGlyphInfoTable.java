package com.ijwfps.core.assets;

import com.mojang.blaze3d.font.GlyphInfo;

/**
 * Pre-allocated static {@link GlyphInfo} lookup table for {@code UnihexProvider.Glyph} widths
 * {@code 0..32}, eliminating ~65,000+ anonymous {@link GlyphInfo} heap allocations per font reload
 * (RFC-037).
 */
public final class UnihexGlyphInfoTable {
    private static final GlyphInfo[] BY_WIDTH = new GlyphInfo[33];

    static {
        for (int w = 0; w < BY_WIDTH.length; w++) {
            final float advance = (float) (w / 2 + 1);
            BY_WIDTH[w] = new FixedUnihexGlyphInfo(advance);
        }
    }

    private UnihexGlyphInfoTable() {}

    public static GlyphInfo forWidth(int width) {
        if (width >= 0 && width < BY_WIDTH.length) {
            return BY_WIDTH[width];
        }
        return new FixedUnihexGlyphInfo((float) (width / 2 + 1));
    }

    private record FixedUnihexGlyphInfo(float advance) implements GlyphInfo {
        @Override
        public float getAdvance() {
            return this.advance;
        }

        @Override
        public float getShadowOffset() {
            return 0.5F;
        }

        @Override
        public float getBoldOffset() {
            return 0.5F;
        }
    }
}
