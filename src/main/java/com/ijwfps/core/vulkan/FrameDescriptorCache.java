package com.ijwfps.core.vulkan;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.function.LongConsumer;

/**
 * Bounded per-submit open-addressed descriptor set and transient {@code VkBufferView} cache.
 *
 * <p>All cached {@code VkDescriptorSet}s come from the active {@code DescriptorPool} of the current
 * submit and remain valid for every render pass and draw within that submit; everything is cleared
 * on {@code submit()}. Both descriptor sets and transient views are strictly capped to prevent
 * unbounded table growth.
 */
public final class FrameDescriptorCache {
    public static final int DEFAULT_MAX_DESCRIPTOR_SETS = 4096;
    public static final int DEFAULT_MAX_TRANSIENT_VIEWS = 1024;

    private static final class SetEntry {
        final long descriptorSetLayout;
        final int uniformCount;
        final int hash;
        final long[] values;
        final long vkDescriptorSet;

        SetEntry(long descriptorSetLayout, int uniformCount, int hash, long[] values, long vkDescriptorSet) {
            this.descriptorSetLayout = descriptorSetLayout;
            this.uniformCount = uniformCount;
            this.hash = hash;
            this.values = values;
            this.vkDescriptorSet = vkDescriptorSet;
        }

        boolean matches(long layout, int count, int hash, long[] scratch) {
            if (this.hash != hash || this.descriptorSetLayout != layout || this.uniformCount != count) {
                return false;
            }
            int len = count * 3;
            for (int i = 0; i < len; i++) {
                if (this.values[i] != scratch[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class ViewEntry {
        final long vkBuffer;
        final long offset;
        final long range;
        final int format;
        final int hash;
        final long vkBufferView;

        ViewEntry(long vkBuffer, long offset, long range, int format, int hash, long vkBufferView) {
            this.vkBuffer = vkBuffer;
            this.offset = offset;
            this.range = range;
            this.format = format;
            this.hash = hash;
            this.vkBufferView = vkBufferView;
        }

        boolean matches(long buffer, long offset, long range, int format, int hash) {
            return this.hash == hash
                    && this.vkBuffer == buffer
                    && this.offset == offset
                    && this.range == range
                    && this.format == format;
        }
    }

    private final int maxDescriptorSets;
    private final int maxTransientViews;

    private SetEntry[] setTable;
    private int setMask;
    private int setSize;
    private int setThreshold;

    private ViewEntry[] viewTable;
    private int viewMask;
    private int viewSize;
    private int viewThreshold;

    public FrameDescriptorCache() {
        this(DEFAULT_MAX_DESCRIPTOR_SETS, DEFAULT_MAX_TRANSIENT_VIEWS);
    }

    public FrameDescriptorCache(int maxDescriptorSets) {
        this(maxDescriptorSets, DEFAULT_MAX_TRANSIENT_VIEWS);
    }

    public FrameDescriptorCache(int maxDescriptorSets, int maxTransientViews) {
        this.maxDescriptorSets = Math.max(64, maxDescriptorSets);
        this.maxTransientViews = Math.max(32, maxTransientViews);

        int setCap = 256;
        this.setTable = new SetEntry[setCap];
        this.setMask = setCap - 1;
        this.setThreshold = (setCap * 3) >>> 2;

        int viewCap = 64;
        this.viewTable = new ViewEntry[viewCap];
        this.viewMask = viewCap - 1;
        this.viewThreshold = (viewCap * 3) >>> 2;
    }

    public static int computeDescriptorHash(long layout, int uniformCount, long[] scratch) {
        long h = HashCommon.mix(layout) ^ uniformCount;
        int len = uniformCount * 3;
        for (int i = 0; i < len; i++) {
            h = HashCommon.mix(h ^ scratch[i]);
        }
        return (int) (h ^ (h >>> 32));
    }

    public long findDescriptorSet(long layout, int uniformCount, int hash, long[] scratch) {
        int idx = hash & this.setMask;
        while (true) {
            SetEntry e = this.setTable[idx];
            if (e == null) {
                return 0L;
            }
            if (e.matches(layout, uniformCount, hash, scratch)) {
                return e.vkDescriptorSet;
            }
            idx = (idx + 1) & this.setMask;
        }
    }

    public void insertDescriptorSet(long layout, int uniformCount, int hash, long[] scratch, long vkDescriptorSet) {
        if (vkDescriptorSet == 0L || this.setSize >= this.maxDescriptorSets) {
            return;
        }
        if (this.setSize + 1 >= this.setThreshold) {
            rehashSets(this.setTable.length << 1);
        }
        int len = uniformCount * 3;
        long[] copy = new long[len];
        System.arraycopy(scratch, 0, copy, 0, len);
        SetEntry entry = new SetEntry(layout, uniformCount, hash, copy, vkDescriptorSet);
        int idx = hash & this.setMask;
        while (this.setTable[idx] != null) {
            idx = (idx + 1) & this.setMask;
        }
        this.setTable[idx] = entry;
        this.setSize++;
    }

    public long findTransientBufferView(long vkBuffer, long offset, long range, int format) {
        int hash = viewHash(vkBuffer, offset, range, format);
        int idx = hash & this.viewMask;
        while (true) {
            ViewEntry e = this.viewTable[idx];
            if (e == null) {
                return 0L;
            }
            if (e.matches(vkBuffer, offset, range, format, hash)) {
                return e.vkBufferView;
            }
            idx = (idx + 1) & this.viewMask;
        }
    }

    /**
     * Inserts a transient {@code VkBufferView} for the current submit.
     *
     * @return {@code true} if cached and owned by {@link #endSubmit(LongConsumer)}, or
     *     {@code false} if the table cap was reached (caller must queue destruction itself).
     */
    public boolean insertTransientBufferView(
            long vkBuffer, long offset, long range, int format, long vkBufferView) {
        if (vkBufferView == 0L || this.viewSize >= this.maxTransientViews) {
            return false;
        }
        if (this.viewSize + 1 >= this.viewThreshold) {
            rehashViews(this.viewTable.length << 1);
        }
        int hash = viewHash(vkBuffer, offset, range, format);
        ViewEntry entry = new ViewEntry(vkBuffer, offset, range, format, hash, vkBufferView);
        int idx = hash & this.viewMask;
        while (this.viewTable[idx] != null) {
            idx = (idx + 1) & this.viewMask;
        }
        this.viewTable[idx] = entry;
        this.viewSize++;
        return true;
    }

    /**
     * Clears per-submit descriptor entries and passes every cached transient {@code VkBufferView}
     * handle created during this submit to {@code queueDestroyer}.
     */
    public void endSubmit(LongConsumer queueDestroyer) {
        if (this.setSize > 0) {
            for (int i = 0; i < this.setTable.length; i++) {
                this.setTable[i] = null;
            }
            this.setSize = 0;
        }
        if (this.viewSize > 0) {
            for (int i = 0; i < this.viewTable.length; i++) {
                ViewEntry e = this.viewTable[i];
                if (e != null) {
                    this.viewTable[i] = null;
                    if (e.vkBufferView != 0L) {
                        queueDestroyer.accept(e.vkBufferView);
                    }
                }
            }
            this.viewSize = 0;
        }
    }

    public int descriptorSetCount() {
        return this.setSize;
    }

    public int transientViewCount() {
        return this.viewSize;
    }

    private static int viewHash(long vkBuffer, long offset, long range, int format) {
        long h = HashCommon.mix(vkBuffer);
        h = HashCommon.mix(h ^ offset);
        h = HashCommon.mix(h ^ range ^ (((long) format) << 32));
        return (int) (h ^ (h >>> 32));
    }

    private void rehashSets(int newCap) {
        SetEntry[] old = this.setTable;
        this.setTable = new SetEntry[newCap];
        this.setMask = newCap - 1;
        this.setThreshold = (newCap * 3) >>> 2;
        for (SetEntry e : old) {
            if (e != null) {
                int idx = e.hash & this.setMask;
                while (this.setTable[idx] != null) {
                    idx = (idx + 1) & this.setMask;
                }
                this.setTable[idx] = e;
            }
        }
    }

    private void rehashViews(int newCap) {
        ViewEntry[] old = this.viewTable;
        this.viewTable = new ViewEntry[newCap];
        this.viewMask = newCap - 1;
        this.viewThreshold = (newCap * 3) >>> 2;
        for (ViewEntry e : old) {
            if (e != null) {
                int idx = e.hash & this.viewMask;
                while (this.viewTable[idx] != null) {
                    idx = (idx + 1) & this.viewMask;
                }
                this.viewTable[idx] = e;
            }
        }
    }
}
