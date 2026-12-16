package com.ijwfps.core.worldgen;

import java.util.Arrays;

/**
 * Bounded {@code float[]} pool for worldgen {@code DensityBufferPool} misses and synchronous
 * {@code MaterialRuleContext.preliminarySurfaceBuffer} allocations ({@code V3-F1}).
 *
 * <p>{@code DensityBufferPool.garbageCollect()} executes on the server tick thread while
 * {@code DensityBufferPool.acquire()} runs on chunk worker threads, so general pooled arrays use a
 * tiny bounded cross-thread locker ({@link #MAX_SHARED_ARRAYS}), whereas synchronous 2D surface
 * buffers inside {@code buildTerrain} stay zero-lock thread-local. {@code MultiNoiseBiomeSource}
 * escapes in a {@code NoiseBiomeResolver} lambda and intentionally does <b>not</b> touch this pool.
 */
public final class IjwfpsDensityFloatPool {
    public static final int MAX_SHARED_ARRAYS = 32;
    public static final int MAX_FLOATS_PER_ARRAY = 131_072; // 512 KiB ceiling per buffer

    private static final Object SHARED_LOCK = new Object();
    private static final float[][] SHARED_ARRAYS = new float[MAX_SHARED_ARRAYS][];
    private static int sharedCount = 0;

    private static final ThreadLocal<WorkerState> STATE = ThreadLocal.withInitial(WorkerState::new);

    private IjwfpsDensityFloatPool() {}

    public static void enterTerrainBuildScope() {
        STATE.get().terrainScopeDepth++;
    }

    public static void exitTerrainBuildScope() {
        WorkerState ws = STATE.get();
        ws.pendingArray = null;
        if (ws.terrainScopeDepth > 0) {
            ws.terrainScopeDepth--;
        }
        if (ws.terrainScopeDepth == 0) {
            for (int i = 0; i < ws.activeSurfaceCount; i++) {
                float[] arr = ws.activeSurfaceArrays[i];
                ws.activeSurfaceArrays[i] = null;
                if (arr != null) {
                    ws.offerLocalSurface(arr);
                }
            }
            ws.activeSurfaceCount = 0;
        }
    }

    public static boolean isInTerrainBuildScope() {
        return STATE.get().terrainScopeDepth > 0;
    }

    public static float[] acquireSurfaceBufferArray(int size) {
        WorkerState ws = STATE.get();
        if (ws.terrainScopeDepth <= 0 || size <= 0 || size > MAX_FLOATS_PER_ARRAY) {
            return new float[size];
        }
        float[] arr = ws.takeBestLocalSurface(size, size * 2);
        if (arr == null) {
            arr = new float[Math.max(size, 256)];
        } else {
            Arrays.fill(arr, 0, size, 0.0F);
        }
        if (ws.activeSurfaceCount < ws.activeSurfaceArrays.length) {
            ws.activeSurfaceArrays[ws.activeSurfaceCount++] = arr;
        }
        return arr;
    }

    public static void prepareSurfaceFloatArray(int size) {
        WorkerState ws = STATE.get();
        if (ws.terrainScopeDepth > 0 && size > 0 && size <= MAX_FLOATS_PER_ARRAY) {
            ws.pendingArray = acquireSurfaceBufferArray(size);
        }
    }

    public static boolean prepareNextFloatArray(int minSize) {
        if (minSize <= 0 || minSize > MAX_FLOATS_PER_ARRAY) {
            return false;
        }
        float[] pooled = takeSharedBest(minSize, minSize * 2);
        if (pooled != null) {
            STATE.get().pendingArray = pooled;
            return true;
        }
        return false;
    }

    public static float[] allocOrTakePending(int size) {
        WorkerState ws = STATE.get();
        float[] pending = ws.pendingArray;
        if (pending != null) {
            ws.pendingArray = null;
            if (pending.length >= size) {
                return pending;
            }
        }
        return new float[size];
    }

    public static void clearPending() {
        STATE.get().pendingArray = null;
    }

    public static void releaseFloatArray(float[] arr) {
        if (arr == null || arr.length <= 0 || arr.length > MAX_FLOATS_PER_ARRAY) {
            return;
        }
        synchronized (SHARED_LOCK) {
            if (sharedCount < MAX_SHARED_ARRAYS) {
                SHARED_ARRAYS[sharedCount++] = arr;
            }
        }
    }

    private static float[] takeSharedBest(int minCapacity, int maxCapacity) {
        synchronized (SHARED_LOCK) {
            int bestIdx = -1;
            int bestLen = maxCapacity + 1;
            for (int i = sharedCount - 1; i >= 0; i--) {
                int len = SHARED_ARRAYS[i].length;
                if (len == minCapacity) {
                    return removeSharedAt(i);
                }
                if (len > minCapacity && len < bestLen) {
                    bestIdx = i;
                    bestLen = len;
                }
            }
            return bestIdx >= 0 ? removeSharedAt(bestIdx) : null;
        }
    }

    private static float[] removeSharedAt(int idx) {
        float[] arr = SHARED_ARRAYS[idx];
        int last = --sharedCount;
        SHARED_ARRAYS[idx] = SHARED_ARRAYS[last];
        SHARED_ARRAYS[last] = null;
        return arr;
    }

    public static void clearAllForTest() {
        STATE.remove();
        synchronized (SHARED_LOCK) {
            Arrays.fill(SHARED_ARRAYS, null);
            sharedCount = 0;
        }
    }

    public static int sharedPoolCountForTest() {
        synchronized (SHARED_LOCK) {
            return sharedCount;
        }
    }

    private static final class WorkerState {
        private final float[][] freeSurfaceArrays = new float[4][];
        private int freeSurfaceCount = 0;
        private final float[][] activeSurfaceArrays = new float[4][];
        private int activeSurfaceCount = 0;
        private int terrainScopeDepth = 0;
        private float[] pendingArray;

        private float[] takeBestLocalSurface(int minCapacity, int maxCapacity) {
            int bestIdx = -1;
            int bestLen = maxCapacity + 1;
            for (int i = this.freeSurfaceCount - 1; i >= 0; i--) {
                int len = this.freeSurfaceArrays[i].length;
                if (len == minCapacity) {
                    return removeAt(i);
                }
                if (len > minCapacity && len < bestLen) {
                    bestIdx = i;
                    bestLen = len;
                }
            }
            return bestIdx >= 0 ? removeAt(bestIdx) : null;
        }

        private float[] removeAt(int idx) {
            float[] arr = this.freeSurfaceArrays[idx];
            int last = --this.freeSurfaceCount;
            this.freeSurfaceArrays[idx] = this.freeSurfaceArrays[last];
            this.freeSurfaceArrays[last] = null;
            return arr;
        }

        private void offerLocalSurface(float[] arr) {
            if (this.freeSurfaceCount < this.freeSurfaceArrays.length) {
                this.freeSurfaceArrays[this.freeSurfaceCount++] = arr;
            }
        }
    }
}
