package com.ijwfps.mixin.d7_ui.text_outline_single_pass;

import com.ijwfps.bridge.render.FontFastAccess;
import com.ijwfps.bridge.render.PreparedTextBuilderFastAccess;
import com.ijwfps.core.render.FontOutlineFastPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Exposes {@link FontFastAccess} and replaces the 8x decode + {@code Style.withColor} allocation
 * storm in {@link Font#prepare8xTextOutline} with single-pass glyph resolution and direct color
 * override (preserving exact 8-pass RNG behavior for {@code §k} obfuscated characters).
 */
@Mixin(Font.class)
public abstract class FontFastOutlineMixin implements FontFastAccess {
    @Shadow
    @Final
    private Font.Provider provider;

    @Shadow
    private GlyphSource getGlyphSource(FontDescription fontLocation) {
        return null;
    }

    @Shadow
    private BakedGlyph getGlyph(int codepoint, Style style) {
        return null;
    }

    @Override
    public GlyphSource ijwfps$getGlyphSource(FontDescription fontLocation) {
        return this.getGlyphSource(fontLocation);
    }

    @Override
    public EffectGlyph ijwfps$getWhiteEffect() {
        return this.provider.effect();
    }

    @Inject(method = "prepare8xTextOutline", at = @At("HEAD"), cancellable = true)
    private void ijwfps$fastPrepare8xTextOutline(
            FormattedCharSequence str,
            float x,
            float y,
            int outlineColor,
            CallbackInfoReturnable<Font.PreparedText> cir) {
        Font.PreparedText output = ((Font) (Object) this).prepareText("", 0.0F, 0.0F, outlineColor, false, 0);
        if (!(output instanceof PreparedTextBuilderFastAccess fastBuilder)) {
            return;
        }
        boolean done =
                FontOutlineFastPath.populate8xOutline(this, str, x, y, outlineColor, fastBuilder, this::getGlyph);
        if (done) {
            cir.setReturnValue(output);
        }
    }
}
