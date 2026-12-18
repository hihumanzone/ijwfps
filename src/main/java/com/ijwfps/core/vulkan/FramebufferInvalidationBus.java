package com.ijwfps.core.vulkan;

import java.util.Arrays;

/**
 * Lock-free-read sequence bus recording closed {@code VkImageView} handles so every
 * {@link FramebufferCache} across all {@code VulkanCommandEncoder} instances invalidates stale
 * {@code VkFramebuffer} entries safely before reuse without acquiring or creating encoders on close().
 */
public final class FramebufferInvalidationBus {
    public static final int RING_CAPACITY = 256;
    private static final int RING_MASK = RING_CAPACITY - 1;

    private final long[] views = new long[RING_CAPACITY];
    private volatile long sequence;

    private FramebufferInvalidationBus() {}

    public static final FramebufferInvalidationBus INSTANCE = new FramebufferInvalidationBus();

    /**
     * Publishes a closed {@code VkImageView} handle. Safe to call from any thread.
     */
    public synchronized void publishClosedView(long vkImageView) {
        if (vkImageView == 0L) {
            return;
        }
        long next = this.sequence + 1L;
        this.views[(int) (next & RING_MASK)] = vkImageView;
        this.sequence = next;
    }

    /**
     * Current monotonic invalidation sequence number. Single volatile read on fast path.
     */
    public long currentSequence() {
        return this.sequence;
    }

    /**
     * Synchronizes a single-threaded {@link FramebufferCache} from {@code seenSeq} up to the latest
     * published sequence, returning the updated sequence number.
     */
    public long drainInto(long seenSeq, FramebufferCache cache) {
        long head = this.sequence;
        if (head == seenSeq) {
            return seenSeq;
        }
        long delta = head - seenSeq;
        if (delta <= 0L || delta > RING_CAPACITY) {
            // Ring wrapped or reset; safely evict all cached framebuffers for deferred destroy
            cache.clearDeferred();
            return head;
        }
        long[] snapshot;
        int count;
        synchronized (this) {
            long latest = this.sequence;
            long currentDelta = latest - seenSeq;
            if (currentDelta == 0L) {
                return seenSeq;
            }
            if (currentDelta < 0L || currentDelta > RING_CAPACITY) {
                cache.clearDeferred();
                return latest;
            }
            head = latest;
            count = (int) currentDelta;
            snapshot = new long[count];
            for (int i = 0; i < count; i++) {
                snapshot[i] = this.views[(int) ((seenSeq + 1L + i) & RING_MASK)];
            }
        }
        for (int i = 0; i < count; i++) {
            cache.invalidateView(snapshot[i]);
        }
        return head;
    }

    /**
     * Clears sequence state (unit tests only).
     */
    public synchronized void resetForTest() {
        Arrays.fill(this.views, 0L);
        this.sequence = 0L;
    }
}
