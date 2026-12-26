package com.ijwfps.mixin.d7_ui.font_ascii_cache;

import com.ijwfps.bridge.render.FontSetAsciiCache;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Direct 256-entry ASCII lookup cache ahead of {@code CodepointMap} and {@code DelayedBake}
 * inside {@link FontSet.Source#getGlyph(int)}.
 */
@Mixin(FontSet.Source.class)
public abstract class FontSetSourceAsciiMixin implements FontSetAsciiCache {
    @Unique
    private BakedGlyph @Nullable [] ijwfps$asciiCache;

    @Override
    public void ijwfps$initAsciiCache(BakedGlyph[] cache) {
        this.ijwfps$asciiCache = cache;
    }

    @Override
    public @Nullable BakedGlyph ijwfps$getAsciiCached(int codepoint) {
        BakedGlyph[] cache = this.ijwfps$asciiCache;
        return (cache != null && (codepoint & ~0xFF) == 0) ? cache[codepoint] : null;
    }

    @Override
    public void ijwfps$putAsciiCached(int codepoint, BakedGlyph glyph) {
        BakedGlyph[] cache = this.ijwfps$asciiCache;
        if (cache != null && (codepoint & ~0xFF) == 0 && glyph != null) {
            cache[codepoint] = glyph;
        }
    }

    @Inject(method = "getGlyph", at = @At("HEAD"), cancellable = true)
    private void ijwfps$fastAsciiGetGlyph(int codepoint, CallbackInfoReturnable<BakedGlyph> cir) {
        BakedGlyph[] cache = this.ijwfps$asciiCache;
        if (cache != null && (codepoint & ~0xFF) == 0) {
            BakedGlyph cached = cache[codepoint];
            if (cached != null) {
                cir.setReturnValue(cached);
            }
        }
    }

    @Inject(method = "getGlyph", at = @At("RETURN"))
    private void ijwfps$populateAsciiCache(int codepoint, CallbackInfoReturnable<BakedGlyph> cir) {
        BakedGlyph[] cache = this.ijwfps$asciiCache;
        if (cache != null && (codepoint & ~0xFF) == 0 && cache[codepoint] == null) {
            BakedGlyph resolved = cir.getReturnValue();
            if (resolved != null) {
                cache[codepoint] = resolved;
            }
        }
    }
}
