package com.ijwfps.mixin.render;

import com.ijwfps.core.render.MipmapFastPath;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces nested 4x4 subpixel weight recomputation and per-pixel {@code NativeImage.getPixel}/{@code setPixel}
 * virtual calls during mipmap generation with direct off-heap RGBA access and precomputed subpixel tables.
 */
@Mixin(MipmapGenerator.class)
public abstract class MipmapGeneratorMixin {
    @Inject(method = "alphaTestCoverage", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$fastAlphaTestCoverage(
            NativeImage image, float alphaRef, float alphaScale, CallbackInfoReturnable<Float> cir) {
        if (image.format() == NativeImage.Format.RGBA && !image.isClosed()) {
            long ptr = ((NativeImagePointerAccessor) (Object) image).ijwfps$getPixelsPtr();
            if (ptr != 0L) {
                cir.setReturnValue(MipmapFastPath.alphaTestCoverageFromMemory(
                        ptr, image.getWidth(), image.getHeight(), alphaRef, alphaScale));
            }
        }
    }

    @Inject(method = "scaleAlphaToCoverage", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$fastScaleAlphaToCoverage(
            NativeImage image,
            float desiredCoverage,
            float alphaRef,
            float alphaBias,
            CallbackInfo ci) {
        if (image.format() == NativeImage.Format.RGBA && !image.isClosed()) {
            long ptr = ((NativeImagePointerAccessor) (Object) image).ijwfps$getPixelsPtr();
            if (ptr != 0L) {
                MipmapFastPath.scaleAlphaToCoverageMemory(
                        ptr, image.getWidth(), image.getHeight(), desiredCoverage, alphaRef, alphaBias);
                ci.cancel();
            }
        }
    }
}
