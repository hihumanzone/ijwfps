package com.ijwfps.core.assets;

import java.util.Arrays;
import org.lwjgl.system.MemoryUtil;

/**
 * Pure off-heap RGBA pixel kernels for {@code MipmapGenerator.alphaTestCoverage},
 * {@code TextureUtil.solidify}, and {@code NativeImage.copyRect} (RFC-038).
 *
 * <p>Uses bounded worker-thread-local scratch arrays so steady-state reload calls allocate zero
 * heap memory, and exposes pure static entry points so Stage S0 {@code jqwik} tests verify 100%
 * bit-exact RGBA output against vanilla across arbitrary dimensions, alpha scales, and overlaps.
 */
public final class TextureFastOps {
    private static final int MAX_CACHED_ROW = 4096;
    private static final int MAX_CACHED_PIXELS = 65_536;
    private static final float[] FX = {0.125F, 0.375F, 0.625F, 0.875F};
    private static final float[] OMT_X = {0.875F, 0.625F, 0.375F, 0.125F};

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        final float[] alphaLut = new float[256];
        float lastAlphaScale = Float.NaN;
        float[] row0 = new float[64];
        float[] row1 = new float[64];
        int[] nearestAbgr = new int[1024];
        int[] queue = new int[1024];
    }

    private TextureFastOps() {}

    /**
     * Exact 0-ULP match to {@code MipmapGenerator.alphaTestCoverage(NativeImage, float, float)} for
     * RGBA buffers using thread-local alpha LUT, row-cached byte-3 reads, and conservative cell
     * min/max early exits.
     */
    public static float alphaTestCoverageRgba(long pixelsPtr, int width, int height, float alphaRef, float alphaScale) {
        if (width <= 1 || height <= 1) {
            return 0.0F / ((width - 1) * (height - 1));
        }
        Scratch sc = SCRATCH.get();
        float[] alphaLut = sc.alphaLut;
        if (Float.floatToRawIntBits(sc.lastAlphaScale) != Float.floatToRawIntBits(alphaScale)) {
            for (int a = 0; a < 256; a++) {
                alphaLut[a] = Math.clamp((a / 255.0F) * alphaScale, 0.0F, 1.0F);
            }
            sc.lastAlphaScale = alphaScale;
        }

        float[] row0;
        float[] row1;
        if (width <= MAX_CACHED_ROW) {
            if (sc.row0.length < width) {
                sc.row0 = new float[width];
                sc.row1 = new float[width];
            }
            row0 = sc.row0;
            row1 = sc.row1;
        } else {
            row0 = new float[width];
            row1 = new float[width];
        }
        loadAlphaRow(pixelsPtr, 0, width, alphaLut, row0);

        // Conservative 2-ULP guard so IEEE-754 rounding can never diverge from vanilla's exact
        // left-to-right (a00 * (1-fx)) * (1-fy) evaluation order.
        float strictAbove = Math.nextUp(Math.nextUp(alphaRef));
        float strictBelow = Math.nextDown(Math.nextDown(alphaRef));

        float coverage = 0.0F;
        for (int y = 0; y < height - 1; y++) {
            loadAlphaRow(pixelsPtr, y + 1, width, alphaLut, row1);
            for (int x = 0; x < width - 1; x++) {
                float a00 = row0[x];
                float a10 = row0[x + 1];
                float a01 = row1[x];
                float a11 = row1[x + 1];

                float maxA = Math.max(Math.max(a00, a10), Math.max(a01, a11));
                if (maxA <= strictBelow) {
                    continue;
                }
                float minA = Math.min(Math.min(a00, a10), Math.min(a01, a11));
                if (minA > strictAbove) {
                    coverage += 1.0F;
                    continue;
                }

                int hits = 0;
                for (int sy = 0; sy < 4; sy++) {
                    float fy = FX[sy];
                    float omtY = OMT_X[sy];
                    for (int sx = 0; sx < 4; sx++) {
                        float fx = FX[sx];
                        float omtX = OMT_X[sx];
                        float alpha = a00 * omtX * omtY + a10 * fx * omtY + a01 * omtX * fy + a11 * fx * fy;
                        if (alpha > alphaRef) {
                            hits++;
                        }
                    }
                }
                coverage += hits * (1.0F / 16.0F);
            }
            float[] tmp = row0;
            row0 = row1;
            row1 = tmp;
        }
        return coverage / ((width - 1) * (height - 1));
    }

    private static void loadAlphaRow(long pixelsPtr, int y, int width, float[] alphaLut, float[] out) {
        long rowPtr = pixelsPtr + ((long) y * width) * 4L + 3L;
        for (int x = 0; x < width; x++) {
            out[x] = alphaLut[MemoryUtil.memGetByte(rowPtr + ((long) x << 2)) & 0xFF];
        }
    }

    /**
     * Exact match to {@code TextureUtil.solidify(NativeImage)} for RGBA buffers using bounded
     * thread-local BFS buffers, single visited+color array, exact vanilla column-major seeding and
     * {@code (+x, -x, +y, -y)} tie-breaking order, and zero redundant opaque-pixel writes.
     */
    public static void solidifyRgba(long pixelsPtr, int width, int height) {
        int total = width * height;
        if (total <= 0) {
            return;
        }
        int[] nearestAbgr;
        int[] queue;
        if (total <= MAX_CACHED_PIXELS) {
            Scratch sc = SCRATCH.get();
            if (sc.nearestAbgr.length < total) {
                sc.nearestAbgr = new int[total];
                sc.queue = new int[total];
            } else {
                Arrays.fill(sc.nearestAbgr, 0, total, 0);
            }
            nearestAbgr = sc.nearestAbgr;
            queue = sc.queue;
        } else {
            nearestAbgr = new int[total];
            queue = new int[total];
        }
        int head = 0;
        int tail = 0;

        // Seed in exact vanilla order: x outer, y inner so equidistant BFS tie-breaking is 100% identical
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int idx = x + y * width;
                int abgr = MemoryUtil.memGetInt(pixelsPtr + ((long) idx << 2));
                if ((abgr & 0xFF000000) != 0) {
                    nearestAbgr[idx] = abgr;
                    queue[tail++] = idx;
                }
            }
        }

        if (tail == 0) {
            // All-transparent image: vanilla writes ARGB.color(0, 0) = 0 to every pixel
            MemoryUtil.memSet(pixelsPtr, 0, (long) total * 4L);
            return;
        }
        if (tail == total) {
            return;
        }

        final int maxX = width - 1;
        final int maxY = height - 1;
        while (head < tail) {
            int idx = queue[head++];
            int color = nearestAbgr[idx];
            int y = idx / width;
            int x = idx - y * width;

            // Exact vanilla DIRECTIONS order: {+1,0}, {-1,0}, {0,+1}, {0,-1}
            if (x < maxX) {
                int nIdx = idx + 1;
                if (nearestAbgr[nIdx] == 0) {
                    nearestAbgr[nIdx] = color;
                    queue[tail++] = nIdx;
                }
            }
            if (x > 0) {
                int nIdx = idx - 1;
                if (nearestAbgr[nIdx] == 0) {
                    nearestAbgr[nIdx] = color;
                    queue[tail++] = nIdx;
                }
            }
            if (y < maxY) {
                int nIdx = idx + width;
                if (nearestAbgr[nIdx] == 0) {
                    nearestAbgr[nIdx] = color;
                    queue[tail++] = nIdx;
                }
            }
            if (y > 0) {
                int nIdx = idx - width;
                if (nearestAbgr[nIdx] == 0) {
                    nearestAbgr[nIdx] = color;
                    queue[tail++] = nIdx;
                }
            }
        }

        // Write ONLY transparent pixels (alpha == 0 -> replace RGB with nearestColor, alpha stays 0)
        for (int idx = 0; idx < total; idx++) {
            long addr = pixelsPtr + ((long) idx << 2);
            int orig = MemoryUtil.memGetInt(addr);
            if ((orig & 0xFF000000) == 0) {
                MemoryUtil.memPutInt(addr, nearestAbgr[idx] & 0x00FFFFFF);
            }
        }
    }

    /**
     * Exact row-wise {@code memCopy} implementation of {@code NativeImage.copyRect} for
     * non-overlapping RGBA rectangles when {@code !swapX}.
     */
    public static void copyRectRgbaNoSwapX(
            long srcPtr,
            int srcWidth,
            long dstPtr,
            int dstWidth,
            int sourceX,
            int sourceY,
            int targetX,
            int targetY,
            int sizeX,
            int sizeY,
            boolean swapY) {
        if (sizeX <= 0 || sizeY <= 0) {
            return;
        }
        long rowBytes = (long) sizeX * 4L;
        long srcStride = (long) srcWidth * 4L;
        long dstStride = (long) dstWidth * 4L;
        if (!swapY && sizeX == srcWidth && sizeX == dstWidth && sourceX == 0 && targetX == 0) {
            MemoryUtil.memCopy(
                    srcPtr + (long) sourceY * srcStride, dstPtr + (long) targetY * dstStride, rowBytes * sizeY);
            return;
        }
        long srcBase = srcPtr + ((long) sourceY * srcWidth + sourceX) * 4L;
        long dstBase = dstPtr + ((long) targetY * dstWidth + targetX) * 4L;
        if (!swapY) {
            for (int y = 0; y < sizeY; y++) {
                MemoryUtil.memCopy(srcBase + y * srcStride, dstBase + y * dstStride, rowBytes);
            }
        } else {
            for (int y = 0; y < sizeY; y++) {
                int dy = sizeY - 1 - y;
                MemoryUtil.memCopy(srcBase + y * srcStride, dstBase + dy * dstStride, rowBytes);
            }
        }
    }
}
