package com.ijwfps.mixin.d7_ui.text_outline_single_pass;

import com.ijwfps.bridge.render.GlyphRendererAccess;
import com.ijwfps.bridge.render.TextFeatureBuilderAccess;
import com.ijwfps.core.render.TextFeatureFastEmitter;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Single-pass direct text and 8x-outline rendering inside {@link TextFeatureRenderer#renderText},
 * bypassing intermediate {@code PreparedTextBuilder}, {@code Style.withColor}, {@code TextColor},
 * and {@code GlyphInstance} allocations.
 */
@Mixin(TextFeatureRenderer.class)
public abstract class TextFeatureRendererFastMixin extends RenderTypeFeatureRenderer<TextFeatureRenderer.Submit>
        implements TextFeatureBuilderAccess {
    @Override
    public VertexConsumer ijwfps$getVertexBuilder(RenderType renderType) {
        return this.getVertexBuilder(renderType);
    }

    @Inject(method = "renderText", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$renderTextSinglePass(
            Font font,
            @org.spongepowered.asm.mixin.injection.Coerce Object glyphRenderer,
            TextFeatureRenderer.Content.Text content,
            CallbackInfo ci) {
        if (glyphRenderer instanceof GlyphRendererAccess access
                && TextFeatureFastEmitter.tryRenderText(
                        font,
                        access,
                        content.string(),
                        content.x(),
                        content.y(),
                        content.color(),
                        content.dropShadow(),
                        content.backgroundColor(),
                        content.outlineColor())) {
            ci.cancel();
        }
    }
}
