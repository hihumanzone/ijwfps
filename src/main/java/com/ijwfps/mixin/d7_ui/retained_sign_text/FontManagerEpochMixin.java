package com.ijwfps.mixin.d7_ui.retained_sign_text;

import com.ijwfps.engine.text.RetainedTextQuadCache;
import net.minecraft.client.Options;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Invalidates {@link RetainedTextQuadCache} on resource-pack reloads, font/Unicode option changes,
 * and {@link FontManager} shutdown ({@code V5-RFC-008}).
 */
@Mixin(FontManager.class)
public abstract class FontManagerEpochMixin {
    @Inject(method = "apply", at = @At("RETURN"))
    private void ijwfps$invalidateOnFontReload(@Coerce Object preparation, ProfilerFiller profiler, CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }

    @Inject(method = "updateOptions", at = @At("RETURN"))
    private void ijwfps$invalidateOnFontOptions(Options options, CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$invalidateOnFontClose(CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }
}
