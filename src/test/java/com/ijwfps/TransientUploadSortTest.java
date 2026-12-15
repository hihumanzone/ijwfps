package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import com.ijwfps.core.vulkan.TransientUploadSorter;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TransientUploadSortTest {
    @Test
    void sortsBufferIndicesByAscendingRemainingSize() {
        int[] sizes = {512, 16, 4096, 64, 16, 1024, 1, 2048, 3, 256, 128, 7, 90, 300, 4000, 2, 777, 15};
        List<ByteBuffer> buffers = new ArrayList<>(sizes.length);
        for (int s : sizes) {
            buffers.add(ByteBuffer.allocate(s));
        }
        int[] order = TransientUploadSorter.sortIndicesByRemaining(buffers);
        int prev = -1;
        for (int idx : order) {
            int rem = buffers.get(idx).remaining();
            if (prev > rem) {
                throw new AssertionError("Order not sorted: " + prev + " > " + rem);
            }
            prev = rem;
        }
        assertEqualsSortedCoverage(order, sizes.length);
    }

    private static void assertEqualsSortedCoverage(int[] order, int expectedLen) {
        int[] sortedIdx = order.clone();
        java.util.Arrays.sort(sortedIdx);
        int[] expected = new int[expectedLen];
        for (int i = 0; i < expectedLen; i++) {
            expected[i] = i;
        }
        assertArrayEquals(expected, sortedIdx);
    }
}
