package com.ijwfps.mixin.d7_ui.text_pass_uninterleave;

import com.ijwfps.core.render.TextFeatureBatchUninterleaver;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two-pass glowing text un-interleaving inside {@link TextFeatureRenderer#buildGroup}
 * ({@code V5-RFC-007}), eliminating interleaved {@code NORMAL <-> POLYGON_OFFSET} draw reopens
 * so {@code RFC-040} zero-copy direct staging stays active on 100% of frames.
 */
@Mixin(TextFeatureRenderer.class)
public abstract class TextFeatureUninterleaveMixin {
    @Inject(method = "buildGroup", at = @At("HEAD"), cancellable = true)
    private void ijwfps$buildGroupUninterleaved(
            FeatureFrameContext context, List<TextFeatureRenderer.Submit> submits, CallbackInfo ci) {
        if (TextFeatureBatchUninterleaver.tryBuildGroup((TextFeatureRenderer) (Object) this, context.font(), submits)) {
            ci.cancel();
        }
    }
}
