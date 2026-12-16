package com.ijwfps.core.compat.sodium;

import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded non-blocking pool of {@code long[4096]} arrays backing Sodium's octree {@code Tree}
 * nodes ({@code TraversableBiForest}, {@code PortalBiForest}).
 *
 * <p>Strictly capped at {@link #MAX_POOLED_ARRAYS} (512 KiB static ceiling). Arrays are returned
 * only after old {@code SectionTree} instances leave {@code RenderSectionManager}'s active
 * {@code cullResults} and {@code renderTree} references ({@code V3-C2}).
 */
public final class SodiumTreeArrayPool {
    public static final int TREE_LONG_LENGTH = 4096;
    public static final int MAX_POOLED_ARRAYS = 16;

    private static final ConcurrentLinkedQueue<long[]> POOL = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger APPROX_SIZE = new AtomicInteger();

    private SodiumTreeArrayPool() {}

    /**
     * Acquires a zero-initialized {@code long[4096]} array.
     */
    public static long[] acquire() {
        long[] arr = POOL.poll();
        if (arr != null) {
            APPROX_SIZE.decrementAndGet();
            Arrays.fill(arr, 0L);
            return arr;
        }
        return new long[TREE_LONG_LENGTH];
    }

    /**
     * Returns an unused {@code long[4096]} array to the bounded pool. Drops safely if invalid or full.
     */
    public static void release(long[] arr) {
        if (arr == null || arr.length != TREE_LONG_LENGTH) {
            return;
        }
        int prev = APPROX_SIZE.get();
        if (prev >= MAX_POOLED_ARRAYS) {
            return;
        }
        if (APPROX_SIZE.incrementAndGet() <= MAX_POOLED_ARRAYS) {
            POOL.offer(arr);
        } else {
            APPROX_SIZE.decrementAndGet();
        }
    }

    /**
     * Empties all pooled arrays (e.g. on renderer shutdown).
     */
    public static void clear() {
        while (POOL.poll() != null) {
            APPROX_SIZE.decrementAndGet();
        }
        if (APPROX_SIZE.get() < 0) {
            APPROX_SIZE.set(0);
        }
    }

    public static int pooledCountForTest() {
        return POOL.size();
    }
}
