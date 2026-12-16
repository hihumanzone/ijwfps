package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.ijwfps.core.worldgen.OreFeatureScratch;
import org.junit.jupiter.api.Test;

final class OreFeatureScratchTest {
    @Test
    void scratchBuffersInitializeExpectedSentinelsAndRespectSizeCaps() {
        OreFeatureScratch scratch = OreFeatureScratch.THREAD_LOCAL.get();
        double[] d1 = scratch.acquireData(64);
        double[] d2 = scratch.acquireData(128);
        assertSame(d1, d2);

        int[] min1 = scratch.acquireColumnMinY(36);
        int[] max1 = scratch.acquireColumnMaxY(36);
        for (int i = 0; i < 36; i++) {
            assertEquals(Integer.MAX_VALUE, min1[i]);
            assertEquals(Integer.MIN_VALUE, max1[i]);
        }

        min1[5] = -10;
        max1[5] = 200;
        int[] min2 = scratch.acquireColumnMinY(64);
        int[] max2 = scratch.acquireColumnMaxY(64);
        for (int i = 0; i < 64; i++) {
            assertEquals(Integer.MAX_VALUE, min2[i]);
            assertEquals(Integer.MIN_VALUE, max2[i]);
        }
    }
}
