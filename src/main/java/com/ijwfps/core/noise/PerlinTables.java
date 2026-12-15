package com.ijwfps.core.noise;

import net.minecraft.SharedConstants;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * High-speed, bit-exact evaluation kernel for {@code PerlinNoise.addToVolume}.
 * Eliminates repeated per-voxel Y/Z wrap/floor/smoothstep calculations and object chasing
 * while preserving exact IEEE-754 float operation order.
 */
public final class PerlinTables {
    private static final double ROUND_OFF = 3.3554432E7D;
    private static final double HALF_ROUND_OFF = Math.nextDown(1.6777216E7D);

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

    private PerlinTables() {}

    public static double wrap(double value) {
        if (SharedConstants.DEBUG_ENABLE_FARLANDS) {
            return value;
        }
        if (value >= -HALF_ROUND_OFF && value < HALF_ROUND_OFF) {
            return value;
        }
        return value - Math.floor(value / ROUND_OFF + 0.5D) * ROUND_OFF;
    }

    public static void addToVolume(
            byte[] perms,
            double offsetX,
            double offsetY,
            double offsetZ,
            DensityBuffer buffer,
            DensityVolume volume,
            double horizontalScale,
            double verticalScale,
            float factor
    ) {
        final int sizeX = volume.sizeX();
        final int sizeZ = volume.sizeZ();
        final int sizeY = volume.sizeY();
        if (sizeX <= 0 || sizeZ <= 0 || sizeY <= 0) {
            return;
        }

        final Scratch s = SCRATCH.get();
        s.ensureY(sizeY);
        s.ensureZ(sizeZ);

        final int[] yFloor = s.yFloor;
        final float[] yFrac = s.yFrac;
        final float[] ySmooth = s.ySmooth;
        for (int y = 0; y < sizeY; y++) {
            double yd = wrap((double) volume.blockY(y) * verticalScale) + offsetY;
            int yf = Mth.floor(yd);
            float dy = (float) (yd - (double) yf);
            yFloor[y] = yf;
            yFrac[y] = dy;
            ySmooth[y] = Mth.smoothstep(dy);
        }

        final int[] zFloor = s.zFloor;
        final float[] zFrac = s.zFrac;
        final float[] zSmooth = s.zSmooth;
        for (int z = 0; z < sizeZ; z++) {
            double zd = wrap((double) volume.blockZ(z) * horizontalScale) + offsetZ;
            int zf = Mth.floor(zd);
            float dz = (float) (zd - (double) zf);
            zFloor[z] = zf;
            zFrac[z] = dz;
            zSmooth[z] = Mth.smoothstep(dz);
        }

        final float[] dst = buffer.asArrayUnsafe();
        final int requiredSize = sizeX * sizeZ * sizeY;
        final boolean directArray = dst != null && dst.length >= requiredSize;
        int outIdx = 0;

        for (int x = 0; x < sizeX; x++) {
            double xd = wrap((double) volume.blockX(x) * horizontalScale) + offsetX;
            int xf = Mth.floor(xd);
            float dx = (float) (xd - (double) xf);
            float dx1 = dx - 1.0f;
            float sx = Mth.smoothstep(dx);
            int px0 = perms[xf & 255] & 255;
            int px1 = perms[(xf + 1) & 255] & 255;

            for (int z = 0; z < sizeZ; z++) {
                int zf = zFloor[z];
                float dz = zFrac[z];
                float dz1 = dz - 1.0f;
                float sz = zSmooth[z];

                int lastFloorY = Integer.MIN_VALUE;
                float dxz000 = 0f, dxz100 = 0f, dxz010 = 0f, dxz110 = 0f;
                float dxz001 = 0f, dxz101 = 0f, dxz011 = 0f, dxz111 = 0f;
                float gy000 = 0f, gy100 = 0f, gy010 = 0f, gy110 = 0f;
                float gy001 = 0f, gy101 = 0f, gy011 = 0f, gy111 = 0f;

                int y = 0;
                while (y < sizeY) {
                    int yf = yFloor[y];
                    if (lastFloorY != yf) {
                        int py00 = perms[(px0 + yf) & 255] & 255;
                        int py01 = perms[(px0 + yf + 1) & 255] & 255;
                        int py10 = perms[(px1 + yf) & 255] & 255;
                        int py11 = perms[(px1 + yf + 1) & 255] & 255;

                        int g000 = perms[(py00 + zf) & 255] & 15;
                        int g100 = perms[(py10 + zf) & 255] & 15;
                        int g010 = perms[(py01 + zf) & 255] & 15;
                        int g110 = perms[(py11 + zf) & 255] & 15;
                        int g001 = perms[(py00 + zf + 1) & 255] & 15;
                        int g101 = perms[(py10 + zf + 1) & 255] & 15;
                        int g011 = perms[(py01 + zf + 1) & 255] & 15;
                        int g111 = perms[(py11 + zf + 1) & 255] & 15;

                        dxz000 = GRAD_X[g000] * dx + GRAD_Z[g000] * dz;
                        gy000 = GRAD_Y[g000];
                        dxz100 = GRAD_X[g100] * dx1 + GRAD_Z[g100] * dz;
                        gy100 = GRAD_Y[g100];
                        dxz010 = GRAD_X[g010] * dx + GRAD_Z[g010] * dz;
                        gy010 = GRAD_Y[g010];
                        dxz110 = GRAD_X[g110] * dx1 + GRAD_Z[g110] * dz;
                        gy110 = GRAD_Y[g110];

                        dxz001 = GRAD_X[g001] * dx + GRAD_Z[g001] * dz1;
                        gy001 = GRAD_Y[g001];
                        dxz101 = GRAD_X[g101] * dx1 + GRAD_Z[g101] * dz1;
                        gy101 = GRAD_Y[g101];
                        dxz011 = GRAD_X[g011] * dx + GRAD_Z[g011] * dz1;
                        gy011 = GRAD_Y[g011];
                        dxz111 = GRAD_X[g111] * dx1 + GRAD_Z[g111] * dz1;
                        gy111 = GRAD_Y[g111];

                        lastFloorY = yf;
                    }

                    // Process contiguous run where floorY == lastFloorY without touching perms
                    if (directArray) {
                        do {
                            float dy = yFrac[y];
                            float dy1 = dy - 1.0f;
                            float sy = ySmooth[y];
                            float v = Mth.lerp3(
                                    sx, sy, sz,
                                    dxz000 + gy000 * dy,
                                    dxz100 + gy100 * dy,
                                    dxz010 + gy010 * dy1,
                                    dxz110 + gy110 * dy1,
                                    dxz001 + gy001 * dy,
                                    dxz101 + gy101 * dy,
                                    dxz011 + gy011 * dy1,
                                    dxz111 + gy111 * dy1
                            );
                            dst[outIdx++] += factor * v;
                            y++;
                        } while (y < sizeY && yFloor[y] == lastFloorY);
                    } else {
                        do {
                            float dy = yFrac[y];
                            float dy1 = dy - 1.0f;
                            float sy = ySmooth[y];
                            float v = Mth.lerp3(
                                    sx, sy, sz,
                                    dxz000 + gy000 * dy,
                                    dxz100 + gy100 * dy,
                                    dxz010 + gy010 * dy1,
                                    dxz110 + gy110 * dy1,
                                    dxz001 + gy001 * dy,
                                    dxz101 + gy101 * dy,
                                    dxz011 + gy011 * dy1,
                                    dxz111 + gy111 * dy1
                            );
                            buffer.addTo(outIdx++, factor * v);
                            y++;
                        } while (y < sizeY && yFloor[y] == lastFloorY);
                    }
                }
            }
        }
    }

    private static final class Scratch {
        int[] yFloor = new int[128];
        float[] yFrac = new float[128];
        float[] ySmooth = new float[128];
        int[] zFloor = new int[32];
        float[] zFrac = new float[32];
        float[] zSmooth = new float[32];

        void ensureY(int len) {
            if (yFloor.length < len) {
                yFloor = new int[len];
                yFrac = new float[len];
                ySmooth = new float[len];
            }
        }

        void ensureZ(int len) {
            if (zFloor.length < len) {
                zFloor = new int[len];
                zFrac = new float[len];
                zSmooth = new float[len];
            }
        }
    }
}
