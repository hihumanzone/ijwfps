package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.chunk.SimpleBitStoragePowerOfTwo;
import java.util.Random;
import net.minecraft.util.SimpleBitStorage;
import org.junit.jupiter.api.Test;

final class SimpleBitStorageFastPathTest {
    @Test
    void powerOfTwoSpecializationMatchesVanillaSimpleBitStorageAcross4096Entries() {
        int[] po2Widths = {1, 2, 4, 8, 16, 32};
        Random rng = new Random(0x264_E2L);

        for (int bits : po2Widths) {
            int shift = SimpleBitStoragePowerOfTwo.powerOfTwoShift(bits);
            int cellShift = SimpleBitStoragePowerOfTwo.cellShift(bits);
            int valuesPerLong = 64 / bits;
            long mask = (1L << bits) - 1L;
            int size = 4096;
            for (int idx = 0; idx < size; idx++) {
                assertEquals(idx / valuesPerLong, idx >>> cellShift, "cellIndex mismatch bits=" + bits);
            }
            SimpleBitStorage ref = new SimpleBitStorage(bits, size);
            long[] cloneData = new long[ref.getRaw().length];

            for (int idx = 0; idx < size; idx++) {
                int val = bits == 32 ? rng.nextInt() & Integer.MAX_VALUE : rng.nextInt(1 << bits);
                int prevRef = ref.getAndSet(idx, val);
                int prevFast = SimpleBitStoragePowerOfTwo.getAndSet(cloneData, idx, val, shift, mask);
                assertEquals(prevRef, prevFast, "getAndSet mismatch at bits=" + bits + " idx=" + idx);
            }

            for (int idx = 0; idx < size; idx++) {
                assertEquals(ref.get(idx), SimpleBitStoragePowerOfTwo.get(cloneData, idx, shift, mask));
            }

            for (int iter = 0; iter < 500; iter++) {
                int idx = rng.nextInt(size);
                int val = bits == 32 ? rng.nextInt() & Integer.MAX_VALUE : rng.nextInt(1 << bits);
                ref.set(idx, val);
                SimpleBitStoragePowerOfTwo.set(cloneData, idx, val, shift, mask);
                assertEquals(ref.get(idx), SimpleBitStoragePowerOfTwo.get(cloneData, idx, shift, mask));
            }
        }

        for (int nonPo2 : new int[] {3, 5, 6, 7, 9, 12, 15, 24}) {
            assertEquals(-1, SimpleBitStoragePowerOfTwo.powerOfTwoShift(nonPo2));
        }
    }
}
