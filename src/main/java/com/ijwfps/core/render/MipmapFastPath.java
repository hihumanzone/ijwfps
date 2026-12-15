package com.ijwfps.core.render;

import net.minecraft.util.Mth;
import org.lwjgl.system.MemoryUtil;

/**
 * Fast bilinear alpha-coverage evaluator and scaler for RGBA textures during mipmap generation.
 * Precomputes the 4x4 subpixel weights and reads/writes off-heap ABGR integers directly via
 * {@link MemoryUtil}, avoiding 5 full-texture {@code NativeImage.getPixel} passes and repeated weight math.
 */
public final class MipmapFastPath {
    private static final float[] DX = new float[4];
    private static final float[] OMDX = new float[4];
    private static final float[] DY = new float[4];
    private static final float[] OMDY = new float[4];

    private static final ThreadLocal<float[]> ALPHA_SCRATCH = ThreadLocal.withInitial(() -> new float[1024]);

    static {
        for (int i = 0; i < 4; i++) {
            float d = (i + 0.5F) / 4.0F;
            DX[i] = d;
            OMDX[i] = 1.0F - d;
            DY[i] = d;
            OMDY[i] = 1.0F - d;
        }
    }

    private MipmapFastPath() {}

    public static float alphaTestCoverageFromMemory(long pixelsPtr, int width, int height, float alphaRef, float alphaScale) {
        float[] alphas = borrowAlphaBuffer(width * height);
        extractAlphasFromMemory(pixelsPtr, width * height, alphas);
        return alphaTestCoverageFromArray(alphas, width, height, alphaRef, alphaScale);
    }

    public static void scaleAlphaToCoverageMemory(
            long pixelsPtr, int width, int height, float desiredCoverage, float alphaRef, float alphaBias) {
        int total = width * height;
        float[] alphas = borrowAlphaBuffer(total);
        extractAlphasFromMemory(pixelsPtr, total, alphas);
        float bestScale = solveBestAlphaScale(alphas, width, height, desiredCoverage, alphaRef);
        applyAlphaScaleToMemory(pixelsPtr, total, alphas, bestScale, alphaBias);
    }

    public static float solveBestAlphaScale(
            float[] alphas, int width, int height, float desiredCoverage, float alphaRef) {
        float minAlpha = 0.0F;
        float maxAlpha = 4.0F;
        float alpha = 1.0F;
        float bestAlpha = 1.0F;
        float minDiff = Float.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            float coverage = alphaTestCoverageFromArray(alphas, width, height, alphaRef, alpha);
            float diff = Math.abs(coverage - desiredCoverage);
            if (diff < minDiff) {
                minDiff = diff;
                bestAlpha = alpha;
            }
            if (coverage < desiredCoverage) {
                minAlpha = alpha;
            } else if (coverage > desiredCoverage) {
                maxAlpha = alpha;
            } else {
                break;
            }
            alpha = (minAlpha + maxAlpha) * 0.5F;
        }
        return bestAlpha;
    }

    public static float alphaTestCoverageFromArray(
            float[] alphas, int width, int height, float alphaRef, float alphaScale) {
        if (width <= 1 || height <= 1) {
            return 0.0F;
        }
        float totalCoverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            int row0 = y * width;
            int row1 = row0 + width;
            float a00 = Math.clamp(alphas[row0] * alphaScale, 0.0F, 1.0F);
            float a01 = Math.clamp(alphas[row1] * alphaScale, 0.0F, 1.0F);
            for (int x = 0; x < width - 1; x++) {
                float a10 = Math.clamp(alphas[row0 + x + 1] * alphaScale, 0.0F, 1.0F);
                float a11 = Math.clamp(alphas[row1 + x + 1] * alphaScale, 0.0F, 1.0F);
                float texelCoverage = 0.0F;
                for (int sy = 0; sy < 4; sy++) {
                    float dy = DY[sy];
                    float omdy = OMDY[sy];
                    float y00 = a00 * 1.0F; // keep identical IEEE-754 order: a00 * omdx * omdy + a10 * dx * omdy
                    for (int sx = 0; sx < 4; sx++) {
                        float dx = DX[sx];
                        float omdx = OMDX[sx];
                        float alpha = y00 * omdx * omdy
                                + a10 * dx * omdy
                                + a01 * omdx * dy
                                + a11 * dx * dy;
                        if (alpha > alphaRef) {
                            texelCoverage += 1.0F;
                        }
                    }
                }
                totalCoverage += texelCoverage / 16.0F;
                a00 = a10;
                a01 = a11;
            }
        }
        return totalCoverage / (float) ((width - 1) * (height - 1));
    }

    public static void extractAlphasFromArgbs(int[] argbs, float[] out) {
        for (int i = 0; i < argbs.length; i++) {
            out[i] = ((argbs[i] >>> 24) & 0xFF) / 255.0F;
        }
    }

    public static void applyAlphaScaleToArgbs(int[] pixels, float[] alphas, float bestScale, float alphaBias) {
        for (int i = 0; i < pixels.length; i++) {
            float a = Math.clamp(alphas[i] * bestScale + alphaBias + 0.025F, 0.0F, 1.0F);
            int byteAlpha = Mth.floor(a * 255.0F);
            pixels[i] = (byteAlpha << 24) | (pixels[i] & 0x00FFFFFF);
        }
    }

    private static void extractAlphasFromMemory(long pixelsPtr, int total, float[] out) {
        for (int i = 0; i < total; i++) {
            int abgr = MemoryUtil.memGetInt(pixelsPtr + ((long) i << 2));
            out[i] = ((abgr >>> 24) & 0xFF) / 255.0F;
        }
    }

    private static void applyAlphaScaleToMemory(
            long pixelsPtr, int total, float[] alphas, float bestScale, float alphaBias) {
        for (int i = 0; i < total; i++) {
            long addr = pixelsPtr + ((long) i << 2);
            float a = Math.clamp(alphas[i] * bestScale + alphaBias + 0.025F, 0.0F, 1.0F);
            int byteAlpha = Mth.floor(a * 255.0F);
            int abgr = MemoryUtil.memGetInt(addr);
            MemoryUtil.memPutInt(addr, (byteAlpha << 24) | (abgr & 0x00FFFFFF));
        }
    }

    private static float[] borrowAlphaBuffer(int needed) {
        float[] buf = ALPHA_SCRATCH.get();
        if (buf.length < needed) {
            buf = new float[Math.max(needed, buf.length << 1)];
            ALPHA_SCRATCH.set(buf);
        }
        return buf;
    }
}
