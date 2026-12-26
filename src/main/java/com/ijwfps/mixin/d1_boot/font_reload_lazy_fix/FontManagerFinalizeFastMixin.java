package com.ijwfps.mixin.d1_boot.font_reload_lazy_fix;

import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.SpaceProvider;
import java.util.List;
import net.minecraft.client.gui.font.AllMissingGlyphProvider;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips the throwaway 65,536-codepoint {@code getGlyph()} warm-up loop in
 * {@link FontManager#finalizeProviderLoading} when every provider in the font set is already a pure
 * in-memory provider ({@link BitmapProvider}, {@link UnihexProvider}, {@link SpaceProvider},
 * {@link AllMissingGlyphProvider}) or ModernFix's {@code LazyGlyphProvider} — preventing parallel
 * reload threads from defeating ModernFix's lazy Unihex decompression under monitor contention.
 *
 * <p>{@code TrueTypeGlyphProvider} and any unknown/modded {@link GlyphProvider} fall back cleanly
 * to vanilla's full warm-up loop (RFC-037).
 */
@Mixin(FontManager.class)
public abstract class FontManagerFinalizeFastMixin {
    @Unique
    private static final String MODERNFIX_LAZY_GLYPH_PROVIDER = "org.embeddedt.modernfix.render.font.LazyGlyphProvider";

    @Inject(method = "finalizeProviderLoading", at = @At("HEAD"), cancellable = true)
    private void ijwfps$skipNoOpProviderWarmup(
            List<GlyphProvider.Conditional> list, GlyphProvider.Conditional fallback, CallbackInfo ci) {
        for (int i = 0, n = list.size(); i < n; i++) {
            if (!ijwfps$isPureInMemoryOrLazy(list.get(i).provider())) {
                return;
            }
        }
        list.add(0, fallback);
        ci.cancel();
    }

    @Unique
    private static boolean ijwfps$isPureInMemoryOrLazy(GlyphProvider provider) {
        return provider instanceof BitmapProvider
                || provider instanceof UnihexProvider
                || provider instanceof SpaceProvider
                || provider instanceof AllMissingGlyphProvider
                || MODERNFIX_LAZY_GLYPH_PROVIDER.equals(provider.getClass().getName());
    }
}
