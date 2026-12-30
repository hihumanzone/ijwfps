package com.ijwfps.mixin.d7_ui.retained_sign_text;

import com.ijwfps.engine.text.RetainedTextQuadCache;
import net.minecraft.client.gui.font.FontTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Invalidates {@link RetainedTextQuadCache} whenever a {@link FontTexture} atlas page is created or
 * closed ({@code V5-RFC-008}).
 */
@Mixin(FontTexture.class)
public abstract class FontTextureEpochMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$bumpEpochOnFontTextureCreate(CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$bumpEpochOnFontTextureClose(CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }
}
