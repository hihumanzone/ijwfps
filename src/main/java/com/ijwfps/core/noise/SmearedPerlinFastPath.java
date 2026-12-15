package com.ijwfps.core.noise;

import net.minecraft.SharedConstants;
import net.minecraft.util.Mth;

/**
 * Vector-friendly, pre-tabulated fast path for {@code SmearedPerlinNoise#addToVolume}.
 * Eliminates repeated Y-column coordinate transforms, boxed {@code Gradient} lookups, and
 * virtual {@code permute}/{@code permuteToGrad} calls while matching vanilla IEEE-754 float math bit-for-bit.
 */
public final class SmearedPerlinFastPath {
    private static final double HALF_ROUND_OFF = Math.nextDown(1.6777216E7D);
    private static final double ROUND_OFF = 3.3554432E7D;

    private static final int[] GRAD_X = {1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0, 1, 0, -1, 0};
    private static final int[] GRAD_Y = {1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1, 1, -1, 1, -1};
    private static final int[] GRAD_Z = {0, 0, 0, 0, 1, 1, -1, -1, 1, 1, -1, -1, 0, 1, 0, -1};

    private static final ThreadLocal<YScratch> Y_SCRATCH = ThreadLocal.withInitial(YScratch::new);

    private SmearedPerlinFastPath() {}

    /**
     * Unpacks signed {@code byte[256]} permutations into unsigned {@code int[256]} values.
     */
    public static int[] unpackPerms(byte[] rawPerms) {
        int[] out = new int[256];
        for (int i = 0; i < 256; i++) {
            out[i] = rawPerms[i] & 255;
        }
        return out;
    }

    /**
     * Executes bit-identical smeared Perlin volume accumulation over a contiguous {@code float[]} buffer.
     */
    public static void addToVolume(
            float[] buf,
            int sizeX,
            int sizeY,
            int sizeZ,
            int minX,
            int minY,
            int minZ,
            int stepX,
            int stepY,
            int stepZ,
            int[] perms,
            double offsetX,
            double offsetY,
            double offsetZ,
            double fudgeYScale,
            double xzScale,
            double yScale,
            float amplitude) {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return;
        }

        YScratch ys = Y_SCRATCH.get();
        ys.ensure(sizeY);
        int[] yFloors = ys.yFloors;
        float[] smoothYs = ys.smoothYs;
        float[] fudgeDeltaYs = ys.fudgeDeltaYs;

        for (int iy = 0; iy < sizeY; iy++) {
            double baseY = (minY + iy * stepY) * yScale;
            double wy = wrapCoord(baseY) + offsetY;
            int yFloor = Mth.floor(wy);
            double ydFrac = wy - yFloor;
            yFloors[iy] = yFloor;
            smoothYs[iy] = Mth.smoothstep((float) ydFrac);
            double sel = (baseY >= 0.0D && baseY < ydFrac) ? baseY : ydFrac;
            double fudgeY = (double) Mth.floor(sel / fudgeYScale + 1.0000000116860974E-7D) * fudgeYScale;
            fudgeDeltaYs[iy] = (float) (ydFrac - fudgeY);
        }

        int outIdx = 0;
        for (int ix = 0; ix < sizeX; ix++) {
            double wx = wrapCoord((minX + ix * stepX) * xzScale) + offsetX;
            int xFloor = Mth.floor(wx);
            float dx = (float) (wx - xFloor);
            float dxMinus1 = dx - 1.0F;
            int pX0 = perms[xFloor & 255];
            int pX1 = perms[(xFloor + 1) & 255];
            float sx = Mth.smoothstep(dx);

            for (int iz = 0; iz < sizeZ; iz++) {
                double wz = wrapCoord((minZ + iz * stepZ) * xzScale) + offsetZ;
                int zFloor = Mth.floor(wz);
                float dz = (float) (wz - zFloor);
                float dzMinus1 = dz - 1.0F;
                float sz = Mth.smoothstep(dz);

                int prevYFloor = Integer.MIN_VALUE;
                float xz000 = 0.0F, xz100 = 0.0F, xz010 = 0.0F, xz110 = 0.0F;
                float xz001 = 0.0F, xz101 = 0.0F, xz011 = 0.0F, xz111 = 0.0F;
                float gy000 = 0.0F, gy100 = 0.0F, gy010 = 0.0F, gy110 = 0.0F;
                float gy001 = 0.0F, gy101 = 0.0F, gy011 = 0.0F, gy111 = 0.0F;

                for (int iy = 0; iy < sizeY; iy++) {
                    int yFloor = yFloors[iy];
                    if (yFloor != prevYFloor) {
                        prevYFloor = yFloor;
                        int p00 = perms[(pX0 + yFloor) & 255];
                        int p01 = perms[(pX0 + yFloor + 1) & 255];
                        int p10 = perms[(pX1 + yFloor) & 255];
                        int p11 = perms[(pX1 + yFloor + 1) & 255];

                        int g000 = perms[(p00 + zFloor) & 255] & 15;
                        int g100 = perms[(p10 + zFloor) & 255] & 15;
                        int g010 = perms[(p01 + zFloor) & 255] & 15;
                        int g110 = perms[(p11 + zFloor) & 255] & 15;
                        int g001 = perms[(p00 + zFloor + 1) & 255] & 15;
                        int g101 = perms[(p10 + zFloor + 1) & 255] & 15;
                        int g011 = perms[(p01 + zFloor + 1) & 255] & 15;
                        int g111 = perms[(p11 + zFloor + 1) & 255] & 15;

                        xz000 = (float) GRAD_X[g000] * dx + (float) GRAD_Z[g000] * dz;
                        gy000 = (float) GRAD_Y[g000];
                        xz100 = (float) GRAD_X[g100] * dxMinus1 + (float) GRAD_Z[g100] * dz;
                        gy100 = (float) GRAD_Y[g100];
                        xz010 = (float) GRAD_X[g010] * dx + (float) GRAD_Z[g010] * dz;
                        gy010 = (float) GRAD_Y[g010];
                        xz110 = (float) GRAD_X[g110] * dxMinus1 + (float) GRAD_Z[g110] * dz;
                        gy110 = (float) GRAD_Y[g110];

                        xz001 = (float) GRAD_X[g001] * dx + (float) GRAD_Z[g001] * dzMinus1;
                        gy001 = (float) GRAD_Y[g001];
                        xz101 = (float) GRAD_X[g101] * dxMinus1 + (float) GRAD_Z[g101] * dzMinus1;
                        gy101 = (float) GRAD_Y[g101];
                        xz011 = (float) GRAD_X[g011] * dx + (float) GRAD_Z[g011] * dzMinus1;
                        gy011 = (float) GRAD_Y[g011];
                        xz111 = (float) GRAD_X[g111] * dxMinus1 + (float) GRAD_Z[g111] * dzMinus1;
                        gy111 = (float) GRAD_Y[g111];
                    }

                    float fy = fudgeDeltaYs[iy];
                    float fyMinus1 = fy - 1.0F;
                    float noise = Mth.lerp3(
                            sx,
                            smoothYs[iy],
                            sz,
                            xz000 + gy000 * fy,
                            xz100 + gy100 * fy,
                            xz010 + gy010 * fyMinus1,
                            xz110 + gy110 * fyMinus1,
                            xz001 + gy001 * fy,
                            xz101 + gy101 * fy,
                            xz011 + gy011 * fyMinus1,
                            xz111 + gy111 * fyMinus1);
                    buf[outIdx++] += amplitude * noise;
                }
            }
        }
    }

    private static double wrapCoord(double v) {
        if (SharedConstants.DEBUG_ENABLE_FARLANDS) {
            return v;
        }
        if (v >= -HALF_ROUND_OFF && v < HALF_ROUND_OFF) {
            return v;
        }
        return v - Math.floor(v / ROUND_OFF + 0.5D) * ROUND_OFF;
    }

    private static final class YScratch {
        int[] yFloors = new int[0];
        float[] smoothYs = new float[0];
        float[] fudgeDeltaYs = new float[0];

        void ensure(int len) {
            if (this.yFloors.length < len) {
                this.yFloors = new int[len];
                this.smoothYs = new float[len];
                this.fudgeDeltaYs = new float[len];
            }
        }
    }
}
