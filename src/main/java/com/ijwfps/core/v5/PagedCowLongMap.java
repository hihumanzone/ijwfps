package com.ijwfps.core.v5;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * Persistent 2-level Copy-on-Write paged map keyed by 64-bit {@code SectionPos} longs
 * ({@code V5-RFC-003}).
 *
 * <p>Groups 3D section coordinates into {@code 4 x 4 x 4 = 64}-slot leaf {@link Page}s via a
 * bijective bit split over {@code SectionPos.asLong(sx, sy, sz)} (works identically for every
 * 64-bit {@code long} key, including {@code 0L}, {@code Long.MIN_VALUE}, and {@code Long.MAX_VALUE},
 * with zero sentinel collisions).
 *
 * <p><b>Concurrency contract:</b> Single writer mutates the writable instance; {@link #snapshot()}
 * advances {@code writerEpoch} in {@code O(1)} (zero array copies at snapshot time) and returns a
 * deeply immutable read-only view. Any subsequent mutation on the writer COW-clones only the small
 * root table (once per epoch, ~4–8 KiB at RD 12) and only the touched 64-entry leaf pages (512 B
 * each), cutting {@code LayerLightSectionStorage.swapSectionMap()} churn from {@code O(N_sections)}
 * (~512 KiB/swap) down to {@code O(Delta_regions)}. Safe for concurrent lock-free readers on x86
 * and ARM64 once published through a {@code volatile} reference ({@code visibleSectionData}).
 */
public final class PagedCowLongMap<V> {
    // SectionPos.asLong(x, y, z) packs: x in [42..63], z in [20..41], y in [0..19].
    // Clearing the bottom 2 bits of each coordinate yields the 4x4x4 region key;
    // extracting those exact 6 bits yields localIdx in [0..63] bijectively for all 64-bit longs.
    private static final long PAGE_KEY_MASK = ~((3L << 42) | (3L << 20) | 3L);
    private static final int PAGE_SIZE = 64;
    private static final int INITIAL_ROOT_CAPACITY = 16;

    private RootTable<V> root;
    private @Nullable Page<V> lastPage;
    private long writerEpoch;
    private final boolean readOnly;

    public PagedCowLongMap() {
        this.writerEpoch = 1L;
        this.readOnly = false;
        this.root = new RootTable<>(INITIAL_ROOT_CAPACITY, this.writerEpoch);
    }

    private PagedCowLongMap(RootTable<V> frozenRoot) {
        this.root = frozenRoot;
        this.writerEpoch = 0L;
        this.readOnly = true;
    }

    public static long pageKey(long key) {
        return key & PAGE_KEY_MASK;
    }

    public static int localIndex(long key) {
        return (((int) key & 3) << 4) | (((int) (key >>> 20) & 3) << 2) | ((int) (key >>> 42) & 3);
    }

    private static int mixSlot(long pageKey, int mask) {
        long h = pageKey * 0x9E3779B97F4A7C15L;
        return (int) ((h ^ (h >>> 32)) & mask);
    }

    @SuppressWarnings("unchecked")
    public @Nullable V get(long key) {
        long pk = key & PAGE_KEY_MASK;
        Page<V> cached = this.lastPage;
        if (cached != null && cached.pageKey == pk) {
            return (V) cached.values[localIndex(key)];
        }
        Page<V> page = findPage(this.root, pk);
        if (page == null) {
            return null;
        }
        this.lastPage = page;
        return (V) page.values[localIndex(key)];
    }

    public boolean containsKey(long key) {
        return this.get(key) != null;
    }

    public int pageCount() {
        return this.root.pageCount;
    }

    public long writerEpoch() {
        return this.writerEpoch;
    }

    /**
     * Returns a deeply immutable snapshot sharing untouched pages with this map in {@code O(1)}.
     */
    public PagedCowLongMap<V> snapshot() {
        if (this.readOnly) {
            return this;
        }
        RootTable<V> frozen = this.root;
        this.writerEpoch++;
        return new PagedCowLongMap<>(frozen);
    }

    @SuppressWarnings("unchecked")
    public @Nullable V put(long key, @Nullable V value) {
        if (this.readOnly) {
            throw new UnsupportedOperationException("Cannot mutate read-only PagedCowLongMap snapshot");
        }
        if (value == null) {
            return this.remove(key);
        }
        long pk = key & PAGE_KEY_MASK;
        int localIdx = localIndex(key);

        // Fast no-op check before COW-cloning root or page if identical reference is already stored.
        Page<V> existing = this.lastPage;
        if (existing == null || existing.pageKey != pk) {
            existing = findPage(this.root, pk);
        }
        if (existing != null) {
            this.lastPage = existing;
            if (existing.values[localIdx] == value) {
                return value;
            }
        }

        RootTable<V> r = this.ensureWritableRoot();
        long[] keys = r.keys;
        Page<V>[] vals = r.vals;
        int mask = r.mask;
        int slot = mixSlot(pk, mask);
        while (true) {
            Page<V> p = vals[slot];
            if (p == null) {
                Page<V> created = new Page<>(pk, this.writerEpoch);
                created.values[localIdx] = value;
                created.count = 1;
                keys[slot] = pk;
                vals[slot] = created;
                this.lastPage = created;
                r.pageCount++;
                if (r.pageCount > r.maxFill) {
                    r.rehash(keys.length << 1);
                }
                return null;
            }
            if (keys[slot] == pk) {
                if (p.epoch != this.writerEpoch) {
                    p = p.copyForEpoch(this.writerEpoch);
                    vals[slot] = p;
                }
                this.lastPage = p;
                V prev = (V) p.values[localIdx];
                p.values[localIdx] = value;
                if (prev == null) {
                    p.count++;
                }
                return prev;
            }
            slot = (slot + 1) & mask;
        }
    }

    @SuppressWarnings("unchecked")
    public @Nullable V remove(long key) {
        if (this.readOnly) {
            throw new UnsupportedOperationException("Cannot mutate read-only PagedCowLongMap snapshot");
        }
        long pk = key & PAGE_KEY_MASK;
        int localIdx = localIndex(key);

        // Read-only pre-check avoids COW cloning root/page when key is absent.
        int slot = findSlot(this.root, pk);
        if (slot < 0) {
            return null;
        }
        Page<V> curPage = this.root.vals[slot];
        if (curPage.values[localIdx] == null) {
            return null;
        }

        RootTable<V> r = this.ensureWritableRoot();
        // ensureWritableRoot preserves exact table length & slot positions.
        Page<V> p = r.vals[slot];
        V prev = (V) p.values[localIdx];
        if (p.count <= 1) {
            // Last entry in this page: prune empty page directly via backward-shift delete.
            if (this.lastPage == p) {
                this.lastPage = null;
            }
            r.removeSlot(slot);
            return prev;
        }
        if (p.epoch != this.writerEpoch) {
            p = p.copyForEpoch(this.writerEpoch);
            r.vals[slot] = p;
        }
        this.lastPage = p;
        p.values[localIdx] = null;
        p.count--;
        return prev;
    }

    private RootTable<V> ensureWritableRoot() {
        RootTable<V> r = this.root;
        if (r.epoch != this.writerEpoch) {
            r = r.copyForEpoch(this.writerEpoch);
            this.root = r;
        }
        return r;
    }

    private static <V> @Nullable Page<V> findPage(RootTable<V> r, long pk) {
        long[] keys = r.keys;
        Page<V>[] vals = r.vals;
        int mask = r.mask;
        int slot = mixSlot(pk, mask);
        while (true) {
            Page<V> p = vals[slot];
            if (p == null) {
                return null;
            }
            if (keys[slot] == pk) {
                return p;
            }
            slot = (slot + 1) & mask;
        }
    }

    private static <V> int findSlot(RootTable<V> r, long pk) {
        long[] keys = r.keys;
        Page<V>[] vals = r.vals;
        int mask = r.mask;
        int slot = mixSlot(pk, mask);
        while (true) {
            Page<V> p = vals[slot];
            if (p == null) {
                return -1;
            }
            if (keys[slot] == pk) {
                return slot;
            }
            slot = (slot + 1) & mask;
        }
    }

    private static final class Page<V> {
        final long pageKey;
        final Object[] values;
        int count;
        final long epoch;

        Page(long pageKey, long epoch) {
            this.pageKey = pageKey;
            this.values = new Object[PAGE_SIZE];
            this.count = 0;
            this.epoch = epoch;
        }

        private Page(long pageKey, Object[] values, int count, long epoch) {
            this.pageKey = pageKey;
            this.values = values;
            this.count = count;
            this.epoch = epoch;
        }

        Page<V> copyForEpoch(long nextEpoch) {
            return new Page<>(this.pageKey, Arrays.copyOf(this.values, PAGE_SIZE), this.count, nextEpoch);
        }
    }

    private static final class RootTable<V> {
        long[] keys;
        Page<V>[] vals;
        int mask;
        int maxFill;
        int pageCount;
        final long epoch;

        @SuppressWarnings("unchecked")
        RootTable(int capacity, long epoch) {
            this.keys = new long[capacity];
            this.vals = (Page<V>[]) new Page<?>[capacity];
            this.mask = capacity - 1;
            this.maxFill = maxFillFor(capacity);
            this.pageCount = 0;
            this.epoch = epoch;
        }

        private RootTable(long[] keys, Page<V>[] vals, int mask, int maxFill, int pageCount, long epoch) {
            this.keys = keys;
            this.vals = vals;
            this.mask = mask;
            this.maxFill = maxFill;
            this.pageCount = pageCount;
            this.epoch = epoch;
        }

        private static int maxFillFor(int capacity) {
            // Load factor ~0.6875 keeps probe chains short while avoiding thrashing.
            return Math.max(1, capacity - (capacity >>> 2) - (capacity >>> 4));
        }

        RootTable<V> copyForEpoch(long nextEpoch) {
            return new RootTable<>(
                    Arrays.copyOf(this.keys, this.keys.length),
                    Arrays.copyOf(this.vals, this.vals.length),
                    this.mask,
                    this.maxFill,
                    this.pageCount,
                    nextEpoch);
        }

        @SuppressWarnings("unchecked")
        void rehash(int newCap) {
            long[] oldKeys = this.keys;
            Page<V>[] oldVals = this.vals;
            long[] newKeys = new long[newCap];
            Page<V>[] newVals = (Page<V>[]) new Page<?>[newCap];
            int newMask = newCap - 1;
            for (int i = 0; i < oldVals.length; i++) {
                Page<V> p = oldVals[i];
                if (p != null) {
                    long pk = oldKeys[i];
                    int slot = mixSlot(pk, newMask);
                    while (newVals[slot] != null) {
                        slot = (slot + 1) & newMask;
                    }
                    newKeys[slot] = pk;
                    newVals[slot] = p;
                }
            }
            this.keys = newKeys;
            this.vals = newVals;
            this.mask = newMask;
            this.maxFill = maxFillFor(newCap);
        }

        void removeSlot(int pos) {
            long[] ks = this.keys;
            Page<V>[] vs = this.vals;
            int m = this.mask;
            this.pageCount--;
            int last;
            while (true) {
                last = pos;
                pos = (pos + 1) & m;
                Page<V> curr;
                while (true) {
                    curr = vs[pos];
                    if (curr == null) {
                        vs[last] = null;
                        ks[last] = 0L;
                        return;
                    }
                    int home = mixSlot(ks[pos], m);
                    if (last <= pos ? (last >= home || home > pos) : (last >= home && home > pos)) {
                        break;
                    }
                    pos = (pos + 1) & m;
                }
                ks[last] = ks[pos];
                vs[last] = curr;
            }
        }
    }
}
