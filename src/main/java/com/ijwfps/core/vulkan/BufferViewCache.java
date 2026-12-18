package com.ijwfps.core.vulkan;

import java.util.function.LongConsumer;

/**
 * Bounded compact inline cache for persistent {@code VkBufferView} handles associated with a single
 * {@code VulkanGpuBuffer}. Capped at {@value #MAX_ENTRIES} entries so linear scan stays O(1) and
 * dynamic ring buffers never accumulate unbounded views.
 */
public final class BufferViewCache {
    private static final int INITIAL_CAP = 4;
    public static final int MAX_ENTRIES = 16;

    private long[] offsets = new long[INITIAL_CAP];
    private long[] ranges = new long[INITIAL_CAP];
    private int[] formats = new int[INITIAL_CAP];
    private long[] views = new long[INITIAL_CAP];
    private int size;

    public boolean isFull() {
        return this.size >= MAX_ENTRIES;
    }

    public long find(long offset, long range, int vkFormat) {
        for (int i = 0; i < this.size; i++) {
            if (this.offsets[i] == offset && this.ranges[i] == range && this.formats[i] == vkFormat) {
                return this.views[i];
            }
        }
        return 0L;
    }

    public boolean put(long offset, long range, int vkFormat, long vkBufferView) {
        if (vkBufferView == 0L || this.size >= MAX_ENTRIES) {
            return false;
        }
        if (this.size == this.offsets.length) {
            int nextCap = Math.min(MAX_ENTRIES, this.offsets.length << 1);
            long[] nOffsets = new long[nextCap];
            long[] nRanges = new long[nextCap];
            int[] nFormats = new int[nextCap];
            long[] nViews = new long[nextCap];
            System.arraycopy(this.offsets, 0, nOffsets, 0, this.size);
            System.arraycopy(this.ranges, 0, nRanges, 0, this.size);
            System.arraycopy(this.formats, 0, nFormats, 0, this.size);
            System.arraycopy(this.views, 0, nViews, 0, this.size);
            this.offsets = nOffsets;
            this.ranges = nRanges;
            this.formats = nFormats;
            this.views = nViews;
        }
        int idx = this.size++;
        this.offsets[idx] = offset;
        this.ranges[idx] = range;
        this.formats[idx] = vkFormat;
        this.views[idx] = vkBufferView;
        return true;
    }

    public void destroyAll(LongConsumer vkBufferViewDestroyer) {
        for (int i = 0; i < this.size; i++) {
            long view = this.views[i];
            if (view != 0L) {
                vkBufferViewDestroyer.accept(view);
                this.views[i] = 0L;
            }
        }
        this.size = 0;
    }

    public int size() {
        return this.size;
    }
}
