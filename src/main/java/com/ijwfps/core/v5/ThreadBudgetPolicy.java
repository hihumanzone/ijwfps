package com.ijwfps.core.v5;

/**
 * Deterministic, capability-only thread priority, EcoQoS, and low-core pacing policy (V5-RFC-001 /
 * V5-RFC-002).
 *
 * <p>Pure MC-independent Layer-1 logic: every decision is a pure function of {@code
 * availableProcessors} and explicit state inputs so every branch is 100% unit-testable offline.
 */
public final class ThreadBudgetPolicy {
    /** Systems with {@code <= 6} logical CPUs receive full low-core arbitration and pacing. */
    public static final int LOW_CORE_THRESHOLD = 6;

    /** Systems with {@code <= 8} logical CPUs still lower background worker priority and enable EcoQoS. */
    public static final int WORKER_ECO_THRESHOLD = 8;

    public static final long STATIONARY_CULL_SLEEP_MS = 40L;
    public static final int STATIONARY_EXTRACT_STRIDE = 3;

    private ThreadBudgetPolicy() {}

    public static boolean isLowCoreSystem(int availableProcessors) {
        return availableProcessors <= LOW_CORE_THRESHOLD;
    }

    /**
     * Returns {@code true} on constrained CPUs ({@code <= 8} logical processors) where active thread
     * arbitration and Windows QoS steering prevent background workers from starving the Render
     * thread. High-core systems ({@code > 8} CPUs) leave vanilla priorities and OS scheduling
     * completely untouched to guarantee zero overhead.
     */
    public static boolean shouldArbitrateSystem(int availableProcessors) {
        return availableProcessors <= WORKER_ECO_THRESHOLD;
    }

    /**
     * Elevates the Render thread to {@link Thread#MAX_PRIORITY} (10), fixing vanilla's
     * {@code availableProcessors() > 4} guard that dropped 4-core PCs to {@code NORM_PRIORITY} (5).
     */
    public static int renderThreadPriority(int availableProcessors) {
        return Thread.MAX_PRIORITY;
    }

    /**
     * Strict hierarchy on low-core CPUs: {@code Render (10) > Server (6) > AsyncCull (3) >
     * Background Workers (1)}. On high-core CPUs ({@code > 6}), preserves vanilla's priority {@code
     * 8}.
     */
    public static int serverThreadPriority(int availableProcessors) {
        return availableProcessors <= LOW_CORE_THRESHOLD ? 6 : 8;
    }

    /**
     * Sets Sodium's Async Cull thread strictly ABOVE background workers ({@code 1}) and BELOW
     * Render ({@code 10}) on low-core systems, preventing priority inversion when the Render thread
     * blocks on {@code consumeCullTaskResults(true)}.
     */
    public static int asyncCullThreadPriority(int availableProcessors) {
        return availableProcessors <= LOW_CORE_THRESHOLD ? 3 : Thread.NORM_PRIORITY;
    }

    /**
     * Lowers background worker threads ({@code Worker-Main}, {@code IO-Worker}, Sodium chunk
     * meshers, EntityCulling raytracer) to {@link Thread#MIN_PRIORITY} (1) on constrained CPUs
     * ({@code <= 8}), leaving high-core systems at vanilla {@link Thread#NORM_PRIORITY} (5).
     */
    public static int backgroundWorkerPriority(int availableProcessors) {
        return availableProcessors <= WORKER_ECO_THRESHOLD ? Thread.MIN_PRIORITY : Thread.NORM_PRIORITY;
    }

    /**
     * Enables Windows EcoQoS ({@code THREAD_POWER_THROTTLING_EXECUTION_SPEED}) for background
     * workers on {@code <= 8} logical CPUs (and on hybrid laptops, steers workers to E-cores and
     * preserves shared package power budget for the Render thread and iGPU).
     */
    public static boolean shouldEnableWorkerEcoQoS(int availableProcessors) {
        return availableProcessors <= WORKER_ECO_THRESHOLD;
    }

    /**
     * Extends EntityCulling's idle sleep delay on low-core CPUs when the camera has not moved since
     * the previous pass, while waking immediately at {@code configuredDelayMs} on any camera move.
     */
    public static long entityCullSleepDelayMs(int availableProcessors, long configuredDelayMs, boolean cameraMoved) {
        if (availableProcessors <= LOW_CORE_THRESHOLD && !cameraMoved) {
            return Math.max(configuredDelayMs, STATIONARY_CULL_SLEEP_MS);
        }
        return configuredDelayMs;
    }

    /**
     * Paces EntityCulling's synchronous Render-thread {@code extractEntityData} (289-chunk scan)
     * when the player remains in the same chunk on low-core CPUs; executes immediately on any
     * chunk-boundary crossing.
     */
    public static boolean shouldSkipStationaryEntityExtract(
            int availableProcessors, boolean sameChunk, int callCounter) {
        if (availableProcessors > LOW_CORE_THRESHOLD || !sameChunk) {
            return false;
        }
        return (callCounter % STATIONARY_EXTRACT_STRIDE) != 0;
    }
}
