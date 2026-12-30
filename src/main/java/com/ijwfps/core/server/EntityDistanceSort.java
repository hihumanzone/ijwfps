package com.ijwfps.core.server;

import java.util.Comparator;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Stable Schwartzian precomputed-distance sort using purely primitive thread-local scratch arrays
 * ({@code double[]} + {@code int[]}) and zero-allocation in-place cycle permutation (RFC-026 +
 * {@code V5-RFC-005}).
 *
 * <p>Eliminates all Old-Gen {@code ThreadLocal Object[]} ZGC store/load barriers during sorting and
 * hoists {@code origin.position()} once outside the loop (reducing ZGC colored-pointer loads from 4
 * to 1 per entity), while preserving exact IEEE-754 {@code Double.compare} stability (including
 * ties, {@code -0.0}/{@code +0.0}, and {@code NaN}) matching Java's {@code TimSort} +
 * {@code Comparator.comparingDouble}.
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
        Vec3 op = origin.position();
        double ox = op.x;
        double oy = op.y;
        double oz = op.z;
        if (n == 2) {
            T a = list.get(0);
            T b = list.get(1);
            double da = distSq(ox, oy, oz, a.position());
            double db = distSq(ox, oy, oz, b.position());
            if (Double.compare(da, db) > 0) {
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
        int[] indices = s.indices;
        boolean sorted = true;
        double prev = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            T e = list.get(i);
            double d = distSq(ox, oy, oz, e.position());
            dists[i] = d;
            indices[i] = i;
            if (i > 0 && Double.compare(prev, d) > 0) {
                sorted = false;
            }
            prev = d;
        }
        if (sorted) {
            return;
        }
        sortIndicesInPlace(indices, dists, n, s);
        applyPermutationInPlace(list, indices, n);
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
        int[] indices = s.indices;
        boolean sorted = true;
        double prev = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            double d = keys[i];
            dists[i] = d;
            indices[i] = i;
            if (i > 0 && Double.compare(prev, d) > 0) {
                sorted = false;
            }
            prev = d;
        }
        if (sorted) {
            return;
        }
        sortIndicesInPlace(indices, dists, n, s);
        applyPermutationInPlace(list, indices, n);
    }

    private static double distSq(double ox, double oy, double oz, Vec3 pos) {
        double dx = ox - pos.x;
        double dy = oy - pos.y;
        double dz = oz - pos.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static void sortIndicesInPlace(int[] indices, double[] dists, int n, Scratch s) {
        if (n <= INSERTION_THRESHOLD) {
            insertionSort(indices, dists, 0, n);
            return;
        }
        for (int start = 0; start < n; start += INSERTION_THRESHOLD) {
            insertionSort(indices, dists, start, Math.min(start + INSERTION_THRESHOLD, n));
        }
        int[] srcIdx = indices;
        double[] srcDists = dists;
        int[] dstIdx = s.tmpIndices;
        double[] dstDists = s.tmpDists;

        for (int width = INSERTION_THRESHOLD; width < n; width <<= 1) {
            for (int left = 0; left < n; left += (width << 1)) {
                int mid = Math.min(left + width, n);
                int right = Math.min(left + (width << 1), n);
                mergeStable(srcIdx, srcDists, dstIdx, dstDists, left, mid, right);
            }
            int[] swapI = srcIdx;
            srcIdx = dstIdx;
            dstIdx = swapI;
            double[] swapD = srcDists;
            srcDists = dstDists;
            dstDists = swapD;
        }
        if (srcIdx != indices) {
            System.arraycopy(srcIdx, 0, indices, 0, n);
        }
    }

    private static void insertionSort(int[] indices, double[] dists, int from, int to) {
        for (int i = from + 1; i < to; i++) {
            double keyDist = dists[i];
            int keyIdx = indices[i];
            int j = i - 1;
            while (j >= from && Double.compare(dists[j], keyDist) > 0) {
                dists[j + 1] = dists[j];
                indices[j + 1] = indices[j];
                j--;
            }
            dists[j + 1] = keyDist;
            indices[j + 1] = keyIdx;
        }
    }

    private static void mergeStable(
            int[] srcIdx, double[] srcDists, int[] dstIdx, double[] dstDists, int left, int mid, int right) {
        int i = left;
        int j = mid;
        int k = left;
        while (i < mid && j < right) {
            if (Double.compare(srcDists[i], srcDists[j]) <= 0) {
                dstDists[k] = srcDists[i];
                dstIdx[k] = srcIdx[i];
                i++;
            } else {
                dstDists[k] = srcDists[j];
                dstIdx[k] = srcIdx[j];
                j++;
            }
            k++;
        }
        if (i < mid) {
            int rem = mid - i;
            System.arraycopy(srcDists, i, dstDists, k, rem);
            System.arraycopy(srcIdx, i, dstIdx, k, rem);
        } else if (j < right) {
            int rem = right - j;
            System.arraycopy(srcDists, j, dstDists, k, rem);
            System.arraycopy(srcIdx, j, dstIdx, k, rem);
        }
    }

    /**
     * Applies permutation {@code newList[i] = oldList[indices[i]]} in-place with zero heap
     * allocations and zero Old-Gen {@code Object[]} scratch buffers.
     */
    private static <T> void applyPermutationInPlace(List<T> list, int[] indices, int n) {
        for (int i = 0; i < n; i++) {
            int target = indices[i];
            if (target < 0 || target == i) {
                continue;
            }
            T saved = list.get(i);
            int hole = i;
            while (true) {
                int next = indices[hole];
                indices[hole] = ~next;
                if (next == i) {
                    list.set(hole, saved);
                    break;
                }
                list.set(hole, list.get(next));
                hole = next;
            }
        }
    }

    private static final class Scratch {
        double[] dists = new double[64];
        int[] indices = new int[64];
        double[] tmpDists = new double[64];
        int[] tmpIndices = new int[64];

        void ensureCapacity(int n) {
            if (this.dists.length < n) {
                int cap = Math.min(Math.max(this.dists.length << 1, n), MAX_SCRATCH_CAPACITY);
                this.dists = new double[cap];
                this.indices = new int[cap];
                this.tmpDists = new double[cap];
                this.tmpIndices = new int[cap];
            }
        }
    }
}
