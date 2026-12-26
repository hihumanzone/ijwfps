package com.ijwfps.mixin.d7_ui.font_ascii_cache;

import com.ijwfps.bridge.render.FontSetAsciiCache;
import java.util.Arrays;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Owns and clears the 256-entry ASCII glyph caches for {@link FontSet}'s {@code anyGlyphs} and
 * {@code nonFishyGlyphs} sources whenever textures or font options reload.
 */
@Mixin(FontSet.class)
public abstract class FontSetAsciiMixin {
    @Shadow
    @Final
    private GlyphSource anyGlyphs;

    @Shadow
    @Final
    private GlyphSource nonFishyGlyphs;

    @Unique
    private final BakedGlyph[] ijwfps$asciiAny = new BakedGlyph[256];

    @Unique
    private final BakedGlyph[] ijwfps$asciiNonFishy = new BakedGlyph[256];

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$attachAsciiCaches(CallbackInfo ci) {
        if (this.anyGlyphs instanceof FontSetAsciiCache anyCache) {
            anyCache.ijwfps$initAsciiCache(this.ijwfps$asciiAny);
        }
        if (this.nonFishyGlyphs instanceof FontSetAsciiCache nonFishyCache) {
            nonFishyCache.ijwfps$initAsciiCache(this.ijwfps$asciiNonFishy);
        }
    }

    @Inject(method = "resetTextures", at = @At("HEAD"))
    private void ijwfps$clearAsciiCaches(CallbackInfo ci) {
        Arrays.fill(this.ijwfps$asciiAny, null);
        Arrays.fill(this.ijwfps$asciiNonFishy, null);
    }
}
