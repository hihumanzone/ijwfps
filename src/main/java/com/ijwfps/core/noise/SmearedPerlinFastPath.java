package com.ijwfps.core.noise;

import net.minecraft.SharedConstants;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * High-speed, bit-exact evaluation kernel for {@code SmearedPerlinNoise#addToVolume}.
 * Matches {@link PerlinTables}: reads raw {@code byte[256]} permutations directly (avoiding
 * per-octave {@code int[256]} L1 bloat), hoists both Y and Z tables, uses {@code float[16]}
 * gradient LUTs, processes contiguous Y-floor spans without permutation reloads, and guards
 * {@code DensityBuffer#asArrayUnsafe()}.
 */
public final class SmearedPerlinFastPath {
    private static final double HALF_ROUND_OFF = Math.nextDown(1.6777216E7D);
    private static final double ROUND_OFF = 3.3554432E7D;

    private static final float[] GRAD_X = {
        1f, -1f,  1f, -1f,  1f, -1f,  1f, -1f,
        0f,  0f,  0f,  0f,  1f,  0f, -1f,  0f
    };
    private static final float[] GRAD_Y = {
        1f,  1f, -1f, -1f,  0f,  0f,  0f,  0f,
        1f, -1f,  1f, -1f,  1f, -1f,  1f, -1f
    };
    private static final float[] GRAD_Z = {
        0f,  0f,  0f,  0f,  1f,  1f, -1f, -1f,
        1f,  1f, -1f, -1f,  0f,  1f,  0f, -1f
    };

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private SmearedPerlinFastPath() {}

    public static void addToVolume(
            byte[] perms,
            double offsetX,
            double offsetY,
            double offsetZ,
            double fudgeYScale,
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude) {
        final int sizeX = volume.sizeX();
        final int sizeY = volume.sizeY();
        final int sizeZ = volume.sizeZ();
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return;
        }

        final Scratch s = SCRATCH.get();
        s.ensureY(sizeY);
        s.ensureZ(sizeZ);

        final int[] yFloors = s.yFloors;
        final float[] smoothYs = s.smoothYs;
        final float[] fudgeDeltaYs = s.fudgeDeltaYs;
        for (int iy = 0; iy < sizeY; iy++) {
            double baseY = (double) volume.blockY(iy) * yScale;
            double wy = wrapCoord(baseY) + offsetY;
            int yFloor = Mth.floor(wy);
            double ydFrac = wy - (double) yFloor;
            yFloors[iy] = yFloor;
            smoothYs[iy] = Mth.smoothstep((float) ydFrac);
            double sel = (baseY >= 0.0D && baseY < ydFrac) ? baseY : ydFrac;
            double fudgeY = (double) Mth.floor(sel / fudgeYScale + 1.0000000116860974E-7D) * fudgeYScale;
            fudgeDeltaYs[iy] = (float) (ydFrac - fudgeY);
        }

        final int[] zFloors = s.zFloors;
        final float[] zFracs = s.zFracs;
        final float[] zSmooths = s.zSmooths;
        for (int iz = 0; iz < sizeZ; iz++) {
            double wz = wrapCoord((double) volume.blockZ(iz) * xzScale) + offsetZ;
            int zFloor = Mth.floor(wz);
            float dz = (float) (wz - (double) zFloor);
            zFloors[iz] = zFloor;
            zFracs[iz] = dz;
            zSmooths[iz] = Mth.smoothstep(dz);
        }

        final float[] dst = buffer.asArrayUnsafe();
        final int requiredSize = sizeX * sizeZ * sizeY;
        final boolean directArray = dst != null && dst.length >= requiredSize;
        int outIdx = 0;

        for (int ix = 0; ix < sizeX; ix++) {
            double wx = wrapCoord((double) volume.blockX(ix) * xzScale) + offsetX;
            int xFloor = Mth.floor(wx);
            float dx = (float) (wx - (double) xFloor);
            float dxMinus1 = dx - 1.0F;
            int pX0 = perms[xFloor & 255] & 255;
            int pX1 = perms[(xFloor + 1) & 255] & 255;
            float sx = Mth.smoothstep(dx);

            for (int iz = 0; iz < sizeZ; iz++) {
                int zFloor = zFloors[iz];
                float dz = zFracs[iz];
                float dzMinus1 = dz - 1.0F;
                float sz = zSmooths[iz];

                int prevYFloor = Integer.MIN_VALUE;
                float xz000 = 0.0F, xz100 = 0.0F, xz010 = 0.0F, xz110 = 0.0F;
                float xz001 = 0.0F, xz101 = 0.0F, xz011 = 0.0F, xz111 = 0.0F;
                float gy000 = 0.0F, gy100 = 0.0F, gy010 = 0.0F, gy110 = 0.0F;
                float gy001 = 0.0F, gy101 = 0.0F, gy011 = 0.0F, gy111 = 0.0F;

                int iy = 0;
                while (iy < sizeY) {
                    int yFloor = yFloors[iy];
                    if (yFloor != prevYFloor) {
                        prevYFloor = yFloor;
                        int p00 = perms[(pX0 + yFloor) & 255] & 255;
                        int p01 = perms[(pX0 + yFloor + 1) & 255] & 255;
                        int p10 = perms[(pX1 + yFloor) & 255] & 255;
                        int p11 = perms[(pX1 + yFloor + 1) & 255] & 255;

                        int g000 = perms[(p00 + zFloor) & 255] & 15;
                        int g100 = perms[(p10 + zFloor) & 255] & 15;
                        int g010 = perms[(p01 + zFloor) & 255] & 15;
                        int g110 = perms[(p11 + zFloor) & 255] & 15;
                        int g001 = perms[(p00 + zFloor + 1) & 255] & 15;
                        int g101 = perms[(p10 + zFloor + 1) & 255] & 15;
                        int g011 = perms[(p01 + zFloor + 1) & 255] & 15;
                        int g111 = perms[(p11 + zFloor + 1) & 255] & 15;

                        xz000 = GRAD_X[g000] * dx + GRAD_Z[g000] * dz;
                        gy000 = GRAD_Y[g000];
                        xz100 = GRAD_X[g100] * dxMinus1 + GRAD_Z[g100] * dz;
                        gy100 = GRAD_Y[g100];
                        xz010 = GRAD_X[g010] * dx + GRAD_Z[g010] * dz;
                        gy010 = GRAD_Y[g010];
                        xz110 = GRAD_X[g110] * dxMinus1 + GRAD_Z[g110] * dz;
                        gy110 = GRAD_Y[g110];

                        xz001 = GRAD_X[g001] * dx + GRAD_Z[g001] * dzMinus1;
                        gy001 = GRAD_Y[g001];
                        xz101 = GRAD_X[g101] * dxMinus1 + GRAD_Z[g101] * dzMinus1;
                        gy101 = GRAD_Y[g101];
                        xz011 = GRAD_X[g011] * dx + GRAD_Z[g011] * dzMinus1;
                        gy011 = GRAD_Y[g011];
                        xz111 = GRAD_X[g111] * dxMinus1 + GRAD_Z[g111] * dzMinus1;
                        gy111 = GRAD_Y[g111];
                    }

                    if (directArray) {
                        do {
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
                            dst[outIdx++] += amplitude * noise;
                            iy++;
                        } while (iy < sizeY && yFloors[iy] == prevYFloor);
                    } else {
                        do {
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
                            buffer.addTo(outIdx++, amplitude * noise);
                            iy++;
                        } while (iy < sizeY && yFloors[iy] == prevYFloor);
                    }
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

    private static final class Scratch {
        int[] yFloors = new int[128];
        float[] smoothYs = new float[128];
        float[] fudgeDeltaYs = new float[128];
        int[] zFloors = new int[32];
        float[] zFracs = new float[32];
        float[] zSmooths = new float[32];

        void ensureY(int len) {
            if (this.yFloors.length < len) {
                this.yFloors = new int[len];
                this.smoothYs = new float[len];
                this.fudgeDeltaYs = new float[len];
            }
        }

        void ensureZ(int len) {
            if (this.zFloors.length < len) {
                this.zFloors = new int[len];
                this.zFracs = new float[len];
                this.zSmooths = new float[len];
            }
        }
    }
}
