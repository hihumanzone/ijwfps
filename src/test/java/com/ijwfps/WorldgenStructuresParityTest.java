package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.noise.AquiferSurfaceCache;
import com.ijwfps.core.noise.PerlinTables;
import com.ijwfps.core.noise.UpscalerScratch;
import net.minecraft.util.LinearCongruentialGenerator;
import org.junit.jupiter.api.Test;

final class WorldgenStructuresParityTest {
    @Test
    void bitwiseFiddleMatchesFloorModAcrossPositiveAndNegativeSeeds() {
        long[] testSeeds = {
            0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE,
            0x7FFF_FFFF_FFFF_FFFFL, -9999999999999L, 42424242L
        };
        for (long seed : testSeeds) {
            long s = seed;
            for (int bx = -5; bx <= 5; bx++) {
                for (int bz = -5; bz <= 5; bz++) {
                    s = LinearCongruentialGenerator.next(s, bx);
                    s = LinearCongruentialGenerator.next(s, bz);
                    int floorMod = Math.floorMod(s >> 24, 1024);
                    int masked = (int) ((s >> 24) & 1023L);
                    assertEquals(floorMod, masked);
                }
            }
        }
    }

    @Test
    void wrapHandlesFarlandsThresholdProperly() {
        assertEquals(0.0, PerlinTables.wrap(0.0));
        assertEquals(-100.25, PerlinTables.wrap(-100.25));
        assertEquals(16777215.5, PerlinTables.wrap(16777215.5));
        // Exact multiple of 3.3554432E7 wraps to 0
        assertEquals(0.0, PerlinTables.wrap(3.3554432E7));
    }

    @Test
    void aquiferSurfaceCachePreservesAllKeysIncludingMinValue() {
        AquiferSurfaceCache cache = new AquiferSurfaceCache();
        int minSlot = AquiferSurfaceCache.slot(Long.MIN_VALUE);
        assertFalse(cache.contains(Long.MIN_VALUE, minSlot));
        cache.put(Long.MIN_VALUE, minSlot, 73);
        assertTrue(cache.contains(Long.MIN_VALUE, minSlot));
        assertEquals(73, cache.valueAt(minSlot));
    }

    @Test
    void upscalerScratchReusesOrGrowsCleanly() {
        UpscalerScratch scratch = UpscalerScratch.get();
        float[] a = scratch.samples(100);
        float[] b = scratch.samples(100);
        assertTrue(a == b);
        float[] c = scratch.samples(512);
        assertTrue(c.length >= 512);
    }
}
