package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

final class LevelChunkTickBitmaskTest {
    @Test
    void trailingZeroIterationMatchesAscendingSectionScanOrder() {
        Random rng = new Random(0x264_E1L);
        boolean[] active = new boolean[24];
        long mask = 0L;

        for (int step = 0; step < 500; step++) {
            int idx = rng.nextInt(24);
            boolean next = rng.nextBoolean();
            active[idx] = next;
            if (next) {
                mask |= (1L << idx);
            } else {
                mask &= ~(1L << idx);
            }

            List<Integer> expected = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                if (active[i]) {
                    expected.add(i);
                }
            }

            List<Integer> actual = new ArrayList<>();
            long m = mask;
            while (m != 0L) {
                int s = Long.numberOfTrailingZeros(m);
                m &= m - 1L;
                actual.add(s);
            }
            assertEquals(expected, actual, "Section iteration order diverged at step " + step);
        }
    }
}
