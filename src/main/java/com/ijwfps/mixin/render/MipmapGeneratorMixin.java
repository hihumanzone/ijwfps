package com.ijwfps.mixin.render;

import com.ijwfps.core.render.MipmapFastPath;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces nested 4x4 subpixel weight recomputation and per-pixel {@code NativeImage.getPixel}/{@code setPixel}
 * virtual calls during mipmap generation with direct off-heap RGBA access and precomputed subpixel tables.
 */
@Mixin(MipmapGenerator.class)
public abstract class MipmapGeneratorMixin {
    /**
     * @author IJWFPS
     * @reason Eliminate Float boxing CallbackInfoReturnable and virtual getPixel() calls during mipmap generation.
     */
    @Overwrite
    private static float alphaTestCoverage(NativeImage image, float alphaRef, float alphaScale) {
        if (image.format() == NativeImage.Format.RGBA && !image.isClosed()) {
            long ptr = ((NativeImagePointerAccessor) (Object) image).ijwfps$getPixelsPtr();
            if (ptr != 0L) {
                return MipmapFastPath.alphaTestCoverageFromMemory(
                        ptr, image.getWidth(), image.getHeight(), alphaRef, alphaScale);
            }
        }
        return ijwfps$alphaTestCoverageFallback(image, alphaRef, alphaScale);
    }

    /**
     * @author IJWFPS
     * @reason Eliminate CallbackInfo allocation and virtual getPixel()/setPixel() calls during alpha rescaling.
     */
    @Overwrite
    private static void scaleAlphaToCoverage(
            NativeImage image, float desiredCoverage, float alphaRef, float alphaBias) {
        if (image.format() == NativeImage.Format.RGBA && !image.isClosed()) {
            long ptr = ((NativeImagePointerAccessor) (Object) image).ijwfps$getPixelsPtr();
            if (ptr != 0L) {
                MipmapFastPath.scaleAlphaToCoverageMemory(
                        ptr, image.getWidth(), image.getHeight(), desiredCoverage, alphaRef, alphaBias);
                return;
            }
        }
        ijwfps$scaleAlphaToCoverageFallback(image, desiredCoverage, alphaRef, alphaBias);
    }

    @Unique
    private static float ijwfps$alphaTestCoverageFallback(NativeImage image, float alphaRef, float alphaScale) {
        int width = image.getWidth();
        int height = image.getHeight();
        float coverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            for (int x = 0; x < width - 1; x++) {
                float a00 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y)) * alphaScale, 0.0F, 1.0F);
                float a10 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y)) * alphaScale, 0.0F, 1.0F);
                float a01 = Math.clamp(ARGB.alphaFloat(image.getPixel(x, y + 1)) * alphaScale, 0.0F, 1.0F);
                float a11 = Math.clamp(ARGB.alphaFloat(image.getPixel(x + 1, y + 1)) * alphaScale, 0.0F, 1.0F);
                float texel = 0.0F;
                for (int sy = 0; sy < 4; sy++) {
                    float fy = (sy + 0.5F) / 4.0F;
                    for (int sx = 0; sx < 4; sx++) {
                        float fx = (sx + 0.5F) / 4.0F;
                        float alpha = a00 * (1.0F - fx) * (1.0F - fy)
                                + a10 * fx * (1.0F - fy)
                                + a01 * (1.0F - fx) * fy
                                + a11 * fx * fy;
                        if (alpha > alphaRef) {
                            texel++;
                        }
                    }
                }
                coverage += texel / 16.0F;
            }
        }
        return coverage / ((width - 1) * (height - 1));
    }

    @Unique
    private static void ijwfps$scaleAlphaToCoverageFallback(
            NativeImage image, float desiredCoverage, float alphaRef, float alphaCutoffBias) {
        float minScale = 0.0F;
        float maxScale = 4.0F;
        float scale = 1.0F;
        float bestScale = 1.0F;
        float bestErr = Float.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            float cur = alphaTestCoverage(image, alphaRef, scale);
            float err = Math.abs(cur - desiredCoverage);
            if (err < bestErr) {
                bestErr = err;
                bestScale = scale;
            }
            if (cur < desiredCoverage) {
                minScale = scale;
            } else if (cur > desiredCoverage) {
                maxScale = scale;
            } else {
                break;
            }
            scale = (minScale + maxScale) * 0.5F;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = image.getPixel(x, y);
                float alpha = Math.clamp(ARGB.alphaFloat(pixel) * bestScale + alphaCutoffBias + 0.025F, 0.0F, 1.0F);
                image.setPixel(x, y, ARGB.color(alpha, pixel));
            }
        }
    }
}
