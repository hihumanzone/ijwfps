package com.ijwfps.core.server;

import java.util.Comparator;
import java.util.List;
import net.minecraft.world.entity.Entity;

/**
 * Stable Schwartzian precomputed-distance sort using bounded thread-local primitive scratch arrays
 * (RFC-026).
 *
 * <p>Cuts {@code 2 N log N} {@link Entity#distanceToSqr(Entity)} calls in
 * {@code NearestLivingEntitySensor} down to {@code N}, while preserving exact {@code Double.compare}
 * stability (including ties, {@code -0.0}/{@code +0.0}, and {@code NaN}) matching Java's
 * {@code TimSort} + {@code Comparator.comparingDouble}.
 */
public final class EntityDistanceSort {
    private static final int INSERTION_THRESHOLD = 32;
    private static final int MAX_SCRATCH_CAPACITY = 2048;

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private EntityDistanceSort() {}

    public static <T extends Entity> void sortByDistance(List<T> list, Entity origin) {
        int n = list.size();
        if (n <= 1) {
            return;
        }
        if (n == 2) {
            T a = list.get(0);
            T b = list.get(1);
            if (Double.compare(origin.distanceToSqr(a), origin.distanceToSqr(b)) > 0) {
                list.set(0, b);
                list.set(1, a);
            }
            return;
        }
        if (n > MAX_SCRATCH_CAPACITY) {
            list.sort(Comparator.comparingDouble(origin::distanceToSqr));
            return;
        }
        Scratch s = SCRATCH.get();
        s.ensureCapacity(n);
        double[] dists = s.dists;
        Object[] objs = s.objs;
        boolean sorted = true;
        double prev = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            T e = list.get(i);
            double d = origin.distanceToSqr(e);
            objs[i] = e;
            dists[i] = d;
            if (i > 0 && Double.compare(prev, d) > 0) {
                sorted = false;
            }
            prev = d;
        }
        if (sorted) {
            clearRefs(objs, n);
            return;
        }
        sortInPlace(objs, dists, n, s);
        writeBackAndClear(list, objs, n);
    }

    /**
     * Pure key-based entry point for S0 {@code jqwik} stability and order equivalence tests.
     */
    public static <T> void sortByPrecomputedKeys(List<T> list, double[] keys) {
        int n = list.size();
        if (n <= 1) {
            return;
        }
        if (n == 2) {
            if (Double.compare(keys[0], keys[1]) > 0) {
                T tmp = list.get(0);
                list.set(0, list.get(1));
                list.set(1, tmp);
            }
            return;
        }
        Scratch s = SCRATCH.get();
        s.ensureCapacity(n);
        double[] dists = s.dists;
        Object[] objs = s.objs;
        for (int i = 0; i < n; i++) {
            objs[i] = list.get(i);
            dists[i] = keys[i];
        }
        sortInPlace(objs, dists, n, s);
        writeBackAndClear(list, objs, n);
    }

    private static void sortInPlace(Object[] objs, double[] dists, int n, Scratch s) {
        if (n <= INSERTION_THRESHOLD) {
            insertionSort(objs, dists, 0, n);
            return;
        }
        // Sort small runs with stable insertion sort, then bottom-up stable merge sort.
        for (int start = 0; start < n; start += INSERTION_THRESHOLD) {
            insertionSort(objs, dists, start, Math.min(start + INSERTION_THRESHOLD, n));
        }
        Object[] srcObjs = objs;
        double[] srcDists = dists;
        Object[] dstObjs = s.tmpObjs;
        double[] dstDists = s.tmpDists;

        for (int width = INSERTION_THRESHOLD; width < n; width <<= 1) {
            for (int left = 0; left < n; left += (width << 1)) {
                int mid = Math.min(left + width, n);
                int right = Math.min(left + (width << 1), n);
                mergeStable(srcObjs, srcDists, dstObjs, dstDists, left, mid, right);
            }
            Object[] swapO = srcObjs;
            srcObjs = dstObjs;
            dstObjs = swapO;
            double[] swapD = srcDists;
            srcDists = dstDists;
            dstDists = swapD;
        }
        if (srcObjs != objs) {
            System.arraycopy(srcObjs, 0, objs, 0, n);
        }
        clearRefs(s.tmpObjs, n);
    }

    private static void insertionSort(Object[] objs, double[] dists, int from, int to) {
        for (int i = from + 1; i < to; i++) {
            double keyDist = dists[i];
            Object keyObj = objs[i];
            int j = i - 1;
            while (j >= from && Double.compare(dists[j], keyDist) > 0) {
                dists[j + 1] = dists[j];
                objs[j + 1] = objs[j];
                j--;
            }
            dists[j + 1] = keyDist;
            objs[j + 1] = keyObj;
        }
    }

    private static void mergeStable(
            Object[] srcObjs, double[] srcDists, Object[] dstObjs, double[] dstDists, int left, int mid, int right) {
        int i = left;
        int j = mid;
        int k = left;
        while (i < mid && j < right) {
            if (Double.compare(srcDists[i], srcDists[j]) <= 0) {
                dstDists[k] = srcDists[i];
                dstObjs[k] = srcObjs[i];
                i++;
            } else {
                dstDists[k] = srcDists[j];
                dstObjs[k] = srcObjs[j];
                j++;
            }
            k++;
        }
        if (i < mid) {
            int rem = mid - i;
            System.arraycopy(srcDists, i, dstDists, k, rem);
            System.arraycopy(srcObjs, i, dstObjs, k, rem);
        } else if (j < right) {
            int rem = right - j;
            System.arraycopy(srcDists, j, dstDists, k, rem);
            System.arraycopy(srcObjs, j, dstObjs, k, rem);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void writeBackAndClear(List<T> list, Object[] objs, int n) {
        for (int i = 0; i < n; i++) {
            list.set(i, (T) objs[i]);
            objs[i] = null;
        }
    }

    private static void clearRefs(Object[] objs, int n) {
        for (int i = 0; i < n; i++) {
            objs[i] = null;
        }
    }

    private static final class Scratch {
        double[] dists = new double[64];
        Object[] objs = new Object[64];
        double[] tmpDists = new double[64];
        Object[] tmpObjs = new Object[64];

        void ensureCapacity(int n) {
            if (this.dists.length < n) {
                int cap = Math.min(Math.max(this.dists.length << 1, n), MAX_SCRATCH_CAPACITY);
                this.dists = new double[cap];
                this.objs = new Object[cap];
                this.tmpDists = new double[cap];
                this.tmpObjs = new Object[cap];
            }
        }
    }
}
