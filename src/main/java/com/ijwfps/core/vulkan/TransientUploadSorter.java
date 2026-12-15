package com.ijwfps.core.vulkan;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Primitive in-place sort for {@code VulkanTransientMemory.multiUpload} ordering buffer indices by
 * ascending {@code ByteBuffer.remaining()}, replacing {@code IntStream.range().boxed()} + {@code IntArrayList}.
 */
public final class TransientUploadSorter {
    private TransientUploadSorter() {}

    public static int[] sortIndicesByRemaining(List<ByteBuffer> buffers) {
        int n = buffers.size();
        int[] indices = new int[n];
        int[] sizes = new int[n];
        for (int i = 0; i < n; i++) {
            indices[i] = i;
            sizes[i] = buffers.get(i).remaining();
        }
        sortIndicesBySizes(indices, sizes, 0, n - 1);
        return indices;
    }

    public static void sortIndicesBySizes(int[] indices, int[] sizes, int lo, int hi) {
        if (hi - lo < 16) {
            for (int i = lo + 1; i <= hi; i++) {
                int key = indices[i];
                int keySize = sizes[key];
                int j = i - 1;
                while (j >= lo && sizes[indices[j]] > keySize) {
                    indices[j + 1] = indices[j];
                    j--;
                }
                indices[j + 1] = key;
            }
            return;
        }
        int mid = (lo + hi) >>> 1;
        int pivot = sizes[indices[mid]];
        int i = lo;
        int j = hi;
        while (i <= j) {
            while (sizes[indices[i]] < pivot) {
                i++;
            }
            while (sizes[indices[j]] > pivot) {
                j--;
            }
            if (i <= j) {
                int tmp = indices[i];
                indices[i] = indices[j];
                indices[j] = tmp;
                i++;
                j--;
            }
        }
        if (lo < j) {
            sortIndicesBySizes(indices, sizes, lo, j);
        }
        if (i < hi) {
            sortIndicesBySizes(indices, sizes, i, hi);
        }
    }
}
