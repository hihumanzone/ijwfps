package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.noise.PerlinTables;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.junit.jupiter.api.Test;

final class PerlinNoiseParityTest {
    @Test
    void bitExactParityAcrossScalesCoordinatesAndOffsets() {
        long[] seeds = {0L, 1L, -1L, 0x123456789ABCDEFL, -9876543210123L};
        double[] hScales = {1.0, 0.25, 0.015625, 3.75, 1e-4};
        double[] vScales = {1.0, 0.5, 0.125, 2.5, 0.0};
        DensityVolume[] volumes = {
            new DensityVolume(16, 64, 16, -32, -64, 48, 1, 1, 1),
            new DensityVolume(5, 33, 5, -20000000, -16, 20000000, 4, 8, 4),
            new DensityVolume(1, 1, 1, 7, 13, -19, 1, 1, 1),
            new DensityVolume(4, 49, 4, 16777210, 0, -16777220, 4, 8, 4)
        };

        for (long seed : seeds) {
            RandomSource rnd = RandomSource.create(seed);
            PerlinNoise noise = new PerlinNoise(rnd);
            byte[] perms = extractPermsViaParityProbe(seed);
            double[] offsets = extractOffsets(seed);

            for (int vIdx = 0; vIdx < volumes.length; vIdx++) {
                DensityVolume vol = volumes[vIdx];
                double hs = hScales[vIdx % hScales.length];
                double vs = vScales[vIdx % vScales.length];
                float factor = (vIdx & 1) == 0 ? 0.5f : -1.25f;

                DensityBuffer vanilla = DensityBuffer.createUnpooled(vol.size());
                DensityBuffer fast = DensityBuffer.createUnpooled(vol.size());
                for (int i = 0; i < vol.size(); i++) {
                    float init = (i % 7) * 0.125f - 0.5f;
                    vanilla.set(i, init);
                    fast.set(i, init);
                }

                noise.addToVolume(vanilla, vol, hs, vs, factor);
                PerlinTables.addToVolume(
                        perms, offsets[0], offsets[1], offsets[2],
                        fast, vol, hs, vs, factor
                );

                for (int i = 0; i < vol.size(); i++) {
                    assertEquals(
                            Float.floatToRawIntBits(vanilla.get(i)),
                            Float.floatToRawIntBits(fast.get(i)),
                            "Mismatch at seed=" + seed + ", vol=" + vIdx + ", idx=" + i
                    );
                }
            }
        }
    }

    private static byte[] extractPermsViaParityProbe(long seed) {
        RandomSource r = RandomSource.create(seed);
        r.nextDouble();
        r.nextDouble();
        r.nextDouble();
        byte[] perms = new byte[256];
        for (int i = 0; i < 256; i++) {
            perms[i] = (byte) i;
        }
        for (int i = 0; i < 256; i++) {
            int j = r.nextInt(256 - i);
            byte tmp = perms[i];
            perms[i] = perms[i + j];
            perms[i + j] = tmp;
        }
        return perms;
    }

    private static double[] extractOffsets(long seed) {
        RandomSource r = RandomSource.create(seed);
        return new double[]{
            r.nextDouble() * 256.0,
            r.nextDouble() * 256.0,
            r.nextDouble() * 256.0
        };
    }
}
