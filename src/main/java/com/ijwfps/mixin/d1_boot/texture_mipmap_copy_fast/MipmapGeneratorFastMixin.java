package com.ijwfps.mixin.d1_boot.texture_mipmap_copy_fast;

import com.ijwfps.core.assets.TextureFastOps;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Accelerates {@link MipmapGenerator#alphaTestCoverage} on RGBA images with row-cached byte-3
 * alpha reads and conservative cell min/max early-exit skipping the 16-subsample bilinear loop on
 * opaque/transparent regions (RFC-038).
 */
@Mixin(MipmapGenerator.class)
public abstract class MipmapGeneratorFastMixin {
    @Inject(method = "alphaTestCoverage", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$fastAlphaTestCoverage(
            NativeImage image, float alphaRef, float alphaScale, CallbackInfoReturnable<Float> cir) {
        if (image.format == NativeImage.Format.RGBA && image.pixels != 0L) {
            int w = image.getWidth();
            int h = image.getHeight();
            if (w > 1 && h > 1) {
                cir.setReturnValue(TextureFastOps.alphaTestCoverageRgba(image.pixels, w, h, alphaRef, alphaScale));
            }
        }
    }
}
