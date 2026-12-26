package com.ijwfps.mixin.d1_boot.font_reload_lazy_fix;

import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.SpaceProvider;
import com.mojang.blaze3d.font.UnbakedGlyph;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.font.AllMissingGlyphProvider;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Defers {@code FontSet.glyphsByWidth} construction (only read by {@link FontSet#getRandomGlyph}
 * for obfuscated {@code §k} text) until first use when every active provider is a pure in-memory
 * provider or ModernFix's {@code LazyGlyphProvider}, eliminating both the 65,536-codepoint main-
 * thread scan and premature {@code UnihexProvider} decompression during reload {@code apply()}.
 *
 * <p>Falls back to the eager flat-array scan for {@code TrueTypeGlyphProvider} or unknown modded
 * providers, and populates {@code glyphsByWidth} identically on first {@link FontSet#getRandomGlyph}
 * call (RFC-037).
 */
@Mixin(FontSet.class)
public abstract class FontSetSelectFastMixin {
    @Unique
    private static final String MODERNFIX_LAZY_GLYPH_PROVIDER = "org.embeddedt.modernfix.render.font.LazyGlyphProvider";

    @Shadow
    @Final
    private Int2ObjectMap<IntList> glyphsByWidth;

    @Unique
    private boolean ijwfps$glyphsByWidthReady = true;

    @Unique
    private GlyphProvider @Nullable [] ijwfps$deferredProviders;

    @Inject(method = "resetTextures", at = @At("HEAD"))
    private void ijwfps$resetDeferredWidthState(CallbackInfo ci) {
        this.ijwfps$glyphsByWidthReady = true;
        this.ijwfps$deferredProviders = null;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$clearDeferredProvidersOnClose(CallbackInfo ci) {
        this.ijwfps$deferredProviders = null;
    }

    @Inject(method = "getRandomGlyph", at = @At("HEAD"))
    private void ijwfps$ensureGlyphsByWidthLoaded(
            RandomSource random, int width, CallbackInfoReturnable<BakedGlyph> cir) {
        if (!this.ijwfps$glyphsByWidthReady) {
            this.ijwfps$glyphsByWidthReady = true;
            GlyphProvider[] selArr = this.ijwfps$deferredProviders;
            this.ijwfps$deferredProviders = null;
            if (selArr != null && selArr.length > 0) {
                ijwfps$populateGlyphsByWidth(selArr, null);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Defer glyphsByWidth scan until first getRandomGlyph() so LazyGlyphProvider stays lazy across reload apply().
     */
    @Overwrite
    private List<GlyphProvider> selectProviders(List<GlyphProvider.Conditional> providers, Set<FontOption> options) {
        int totalProviders = providers.size();
        List<GlyphProvider> selected = new ArrayList<>(totalProviders);
        boolean allLazySafe = true;

        for (int i = 0; i < totalProviders; i++) {
            GlyphProvider.Conditional conditional = providers.get(i);
            if (conditional.filter().apply(options)) {
                GlyphProvider provider = conditional.provider();
                selected.add(provider);
                if (!ijwfps$isLazySafe(provider)) {
                    allLazySafe = false;
                }
            }
        }

        int selCount = selected.size();
        if (selCount == 0) {
            this.ijwfps$glyphsByWidthReady = true;
            this.ijwfps$deferredProviders = null;
            return List.of();
        }

        GlyphProvider[] selArr = selected.toArray(new GlyphProvider[selCount]);
        if (allLazySafe) {
            this.ijwfps$deferredProviders = selArr;
            this.ijwfps$glyphsByWidthReady = false;
            List<GlyphProvider> active = new ArrayList<>(selCount);
            for (int p = 0; p < selCount; p++) {
                if (!(selArr[p] instanceof AllMissingGlyphProvider)) {
                    active.add(selArr[p]);
                }
            }
            return List.copyOf(active);
        }

        this.ijwfps$deferredProviders = null;
        this.ijwfps$glyphsByWidthReady = true;
        boolean[] used = new boolean[selCount];
        ijwfps$populateGlyphsByWidth(selArr, used);
        List<GlyphProvider> result = new ArrayList<>(selCount);
        for (int p = 0; p < selCount; p++) {
            if (used[p]) {
                result.add(selArr[p]);
            }
        }
        return List.copyOf(result);
    }

    @Unique
    private void ijwfps$populateGlyphsByWidth(GlyphProvider[] selArr, boolean @Nullable [] used) {
        int selCount = selArr.length;
        IntSet supportedGlyphs = new IntOpenHashSet(256);
        for (int p = 0; p < selCount; p++) {
            supportedGlyphs.addAll(selArr[p].getSupportedGlyphs());
        }
        Int2ObjectMap<IntList> byWidth = this.glyphsByWidth;
        IntIterator it = supportedGlyphs.iterator();
        while (it.hasNext()) {
            int codepoint = it.nextInt();
            for (int p = 0; p < selCount; p++) {
                UnbakedGlyph glyph = selArr[p].getGlyph(codepoint);
                if (glyph != null) {
                    if (used != null) {
                        used[p] = true;
                    }
                    var info = glyph.info();
                    if (info != SpecialGlyphs.MISSING) {
                        int w = Mth.ceil(info.getAdvance(false));
                        IntList bucket = byWidth.get(w);
                        if (bucket == null) {
                            bucket = new IntArrayList();
                            byWidth.put(w, bucket);
                        }
                        bucket.add(codepoint);
                    }
                    break;
                }
            }
        }
    }

    @Unique
    private static boolean ijwfps$isLazySafe(GlyphProvider provider) {
        return provider instanceof BitmapProvider
                || provider instanceof UnihexProvider
                || provider instanceof SpaceProvider
                || provider instanceof AllMissingGlyphProvider
                || MODERNFIX_LAZY_GLYPH_PROVIDER.equals(provider.getClass().getName());
    }
}
