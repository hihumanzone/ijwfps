package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.noise.SmearedPerlinFastPath;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.junit.jupiter.api.Test;

final class SmearedPerlinParityTest {
    @Test
    void bitExactParityAcrossScalesFudgeAndVolumes() {
        long[] seeds = {0L, 42L, -1L, 0xCAFEBABE12345678L};
        double[] fudgeScales = {8.0D, 4.0D, 16.0D, 1.5D};
        double[] xzScales = {0.25D, 1.0D, 0.015625D, 2.5D};
        double[] yScales = {0.5D, 1.0D, 0.125D, 0.25D};
        DensityVolume[] volumes = {
            new DensityVolume(8, 32, 8, -32, -64, 48, 2, 2, 2),
            new DensityVolume(5, 49, 5, -20000000, -16, 20000000, 4, 8, 4),
            new DensityVolume(4, 24, 4, 0, 0, 0, 4, 4, 4),
            new DensityVolume(1, 5, 1, -17, 13, 9, 1, 3, 1)
        };

        for (int sIdx = 0; sIdx < seeds.length; sIdx++) {
            long seed = seeds[sIdx];
            double fudge = fudgeScales[sIdx];
            RandomSource rnd = RandomSource.create(seed);
            SmearedPerlinNoise noise = new SmearedPerlinNoise(rnd, fudge);
            byte[] perms = extractPermsViaParityProbe(seed);
            int[] unpacked = SmearedPerlinFastPath.unpackPerms(perms);
            double[] offsets = extractOffsets(seed);

            for (int vIdx = 0; vIdx < volumes.length; vIdx++) {
                DensityVolume vol = volumes[vIdx];
                double xzs = xzScales[vIdx];
                double ys = yScales[vIdx];
                float amp = (vIdx & 1) == 0 ? 0.75F : -1.5F;

                DensityBuffer vanilla = DensityBuffer.createUnpooled(vol.size());
                DensityBuffer fast = DensityBuffer.createUnpooled(vol.size());
                for (int i = 0; i < vol.size(); i++) {
                    float init = (i % 11) * 0.125F - 0.375F;
                    vanilla.set(i, init);
                    fast.set(i, init);
                }

                noise.addToVolume(vanilla, vol, xzs, ys, amp);
                SmearedPerlinFastPath.addToVolume(
                        fast.asArrayUnsafe(),
                        vol.sizeX(),
                        vol.sizeY(),
                        vol.sizeZ(),
                        vol.minBlockX(),
                        vol.minBlockY(),
                        vol.minBlockZ(),
                        vol.stepBlockX(),
                        vol.stepBlockY(),
                        vol.stepBlockZ(),
                        unpacked,
                        offsets[0],
                        offsets[1],
                        offsets[2],
                        fudge,
                        xzs,
                        ys,
                        amp);

                for (int i = 0; i < vol.size(); i++) {
                    assertEquals(
                            Float.floatToRawIntBits(vanilla.get(i)),
                            Float.floatToRawIntBits(fast.get(i)),
                            "Mismatch at seed=" + seed + ", vol=" + vIdx + ", idx=" + i);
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
        return new double[] {r.nextDouble() * 256.0D, r.nextDouble() * 256.0D, r.nextDouble() * 256.0D};
    }
}
