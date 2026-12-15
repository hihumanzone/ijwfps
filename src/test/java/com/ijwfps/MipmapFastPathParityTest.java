package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.render.MipmapFastPath;
import java.util.Random;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

class MipmapFastPathParityTest {
    @Test
    void bitExactParityWithVanillaAlphaCoverageAndScaling() {
        Random rng = new Random(0x123456789ABCDEFL);
        for (int trial = 0; trial < 20; trial++) {
            int w = 16;
            int h = 16;
            int[] vanillaPixels = new int[w * h];
            int[] fastPixels = new int[w * h];
            for (int i = 0; i < vanillaPixels.length; i++) {
                int argb = rng.nextInt();
                vanillaPixels[i] = argb;
                fastPixels[i] = argb;
            }
            float desired = 0.25F + rng.nextFloat() * 0.5F;
            float alphaRef = 0.5F;
            float alphaBias = 0.05F;

            vanillaScaleAlpha(vanillaPixels, w, h, desired, alphaRef, alphaBias);

            float[] alphas = new float[w * h];
            MipmapFastPath.extractAlphasFromArgbs(fastPixels, alphas);
            float best = MipmapFastPath.solveBestAlphaScale(alphas, w, h, desired, alphaRef);
            MipmapFastPath.applyAlphaScaleToArgbs(fastPixels, alphas, best, alphaBias);

            assertArrayEquals(vanillaPixels, fastPixels, "Trial " + trial + " deviated from vanilla");
        }
    }

    private static float vanillaAlphaTestCoverage(int[] pixels, int w, int h, float alphaRef, float alphaScale) {
        float total = 0.0F;
        for (int y = 0; y < h - 1; y++) {
            for (int x = 0; x < w - 1; x++) {
                float a00 = Math.clamp(ARGB.alphaFloat(pixels[y * w + x]) * alphaScale, 0.0F, 1.0F);
                float a10 = Math.clamp(ARGB.alphaFloat(pixels[y * w + x + 1]) * alphaScale, 0.0F, 1.0F);
                float a01 = Math.clamp(ARGB.alphaFloat(pixels[(y + 1) * w + x]) * alphaScale, 0.0F, 1.0F);
                float a11 = Math.clamp(ARGB.alphaFloat(pixels[(y + 1) * w + x + 1]) * alphaScale, 0.0F, 1.0F);
                float hits = 0.0F;
                for (int sy = 0; sy < 4; sy++) {
                    float dy = (sy + 0.5F) / 4.0F;
                    for (int sx = 0; sx < 4; sx++) {
                        float dx = (sx + 0.5F) / 4.0F;
                        float c = a00 * (1.0F - dx) * (1.0F - dy)
                                + a10 * dx * (1.0F - dy)
                                + a01 * (1.0F - dx) * dy
                                + a11 * dx * dy;
                        if (c > alphaRef) {
                            hits += 1.0F;
                        }
                    }
                }
                total += hits / 16.0F;
            }
        }
        return total / (float) ((w - 1) * (h - 1));
    }

    private static void vanillaScaleAlpha(int[] pixels, int w, int h, float desired, float alphaRef, float alphaBias) {
        float minAlpha = 0.0F;
        float maxAlpha = 4.0F;
        float alpha = 1.0F;
        float bestAlpha = 1.0F;
        float minDiff = Float.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            float cov = vanillaAlphaTestCoverage(pixels, w, h, alphaRef, alpha);
            float diff = Math.abs(cov - desired);
            if (diff < minDiff) {
                minDiff = diff;
                bestAlpha = alpha;
            }
            if (cov < desired) {
                minAlpha = alpha;
            } else if (cov > desired) {
                maxAlpha = alpha;
            } else {
                break;
            }
            alpha = (minAlpha + maxAlpha) * 0.5F;
        }
        for (int i = 0; i < pixels.length; i++) {
            float a = Math.clamp(ARGB.alphaFloat(pixels[i]) * bestAlpha + alphaBias + 0.025F, 0.0F, 1.0F);
            pixels[i] = ARGB.color(a, pixels[i]);
        }
        assertEquals(Mth.floor(0.5F * 255.0F), ARGB.as8BitChannel(0.5F));
    }
}
