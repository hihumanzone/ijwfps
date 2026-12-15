package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.noise.XoroshiroFastMath;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.junit.jupiter.api.Test;

final class XoroshiroFastMathParityTest {
    @Test
    void bitExactParityAcrossRandomFactoriesAndCoordinates() {
        long[][] seeds = {
            {0L, 0L},
            {1L, 0L},
            {0L, -1L},
            {0x123456789ABCDEFL, -98765432101234567L}
        };
        int[] xs = {-30000000, -17, -1, 0, 1, 16, 512, 30000000};
        int[] ys = {-64, -1, 0, 5, 64, 319};
        int[] zs = {-30000000, -48, -1, 0, 7, 1024, 30000000};

        for (long[] pair : seeds) {
            XoroshiroRandomSource.XoroshiroPositionalRandomFactory factory =
                    new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(pair[0], pair[1]);
            for (int x : xs) {
                for (int y : ys) {
                    for (int z : zs) {
                        float expected = factory.at(x, y, z).nextFloat();
                        float actual = XoroshiroFastMath.nextFloatAt(pair[0], pair[1], x, y, z);
                        assertEquals(
                                Float.floatToRawIntBits(expected),
                                Float.floatToRawIntBits(actual),
                                "Mismatch at (" + x + "," + y + "," + z + ")");
                    }
                }
            }
        }
    }
}
