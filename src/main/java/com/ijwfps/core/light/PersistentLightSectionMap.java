package com.ijwfps.core.light;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import net.minecraft.world.level.chunk.DataLayer;
import org.jspecify.annotations.Nullable;

/**
 * 8x8 chunk super-region persistent map backing {@code DataLayerStorageMap} snapshots
 * ({@code V3-D1}).
 *
 * <p>On {@link #snapshot()}, only unfrozen dirty 8x8 buckets are marked frozen and the small
 * super-region index arrays are shallow-copied; subsequent mutations copy only the touched 8x8
 * bucket while lock-free readers traverse frozen buckets safely.
 */
public final class PersistentLightSectionMap {
    private static final int INITIAL_ROOT_CAPACITY = 16;
    private static final int INITIAL_BUCKET_CAPACITY = 16;

    private long[] regionKeys;
    private RegionBucket[] buckets;
    private int mask;
    private int maxFill;
    private int nonZeroRegions;
    private @Nullable RegionBucket zeroRegion;
    private int totalSize;

    public PersistentLightSectionMap() {
        this.regionKeys = new long[INITIAL_ROOT_CAPACITY];
        this.buckets = new RegionBucket[INITIAL_ROOT_CAPACITY];
        this.mask = INITIAL_ROOT_CAPACITY - 1;
        this.maxFill = maxFill(INITIAL_ROOT_CAPACITY);
    }

    private PersistentLightSectionMap(
        long[] regionKeys,
        RegionBucket[] buckets,
        int mask,
        int maxFill,
        int nonZeroRegions,
        @Nullable RegionBucket zeroRegion,
        int totalSize
    ) {
        this.regionKeys = regionKeys;
        this.buckets = buckets;
        this.mask = mask;
        this.maxFill = maxFill;
        this.nonZeroRegions = nonZeroRegions;
        this.zeroRegion = zeroRegion;
        this.totalSize = totalSize;
    }

    public static PersistentLightSectionMap fromFastutil(Long2ObjectOpenHashMap<DataLayer> source) {
        PersistentLightSectionMap copy = new PersistentLightSectionMap();
        if (source != null && !source.isEmpty()) {
            for (Long2ObjectMap.Entry<DataLayer> entry : source.long2ObjectEntrySet()) {
                copy.put(entry.getLongKey(), entry.getValue());
            }
        }
        return copy;
    }

    public static long regionKey(long sectionPos) {
        int regionX = (int) (sectionPos >> 42) >> 3;
        int regionZ = (int) (sectionPos << 22 >> 42) >> 3;
        return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
    }

    public @Nullable DataLayer get(long sectionPos) {
        RegionBucket bucket = findBucket(regionKey(sectionPos));
        return bucket != null ? bucket.get(sectionPos) : null;
    }

    public boolean containsKey(long sectionPos) {
        RegionBucket bucket = findBucket(regionKey(sectionPos));
        return bucket != null && bucket.containsKey(sectionPos);
    }

    public int size() {
        return this.totalSize;
    }

    public boolean isEmpty() {
        return this.totalSize == 0;
    }

    public @Nullable DataLayer put(long sectionPos, DataLayer layer) {
        if (layer == null) {
            return remove(sectionPos);
        }
        long rKey = regionKey(sectionPos);
        RegionBucket bucket = getOrCreateMutableBucket(rKey);
        DataLayer prev = bucket.put(sectionPos, layer);
        if (prev == null) {
            this.totalSize++;
        }
        return prev;
    }

    public @Nullable DataLayer remove(long sectionPos) {
        long rKey = regionKey(sectionPos);
        RegionBucket bucket = findBucket(rKey);
        if (bucket == null) {
            return null;
        }
        if (bucket.frozen) {
            if (!bucket.containsKey(sectionPos)) {
                return null;
            }
            bucket = replaceWithMutableBucket(rKey, bucket);
        }
        DataLayer removed = bucket.remove(sectionPos);
        if (removed != null) {
            this.totalSize--;
            if (bucket.isEmpty()) {
                removeBucket(rKey);
            }
        }
        return removed;
    }

    public DataLayer copyDataLayer(long sectionPos) {
        DataLayer existing = get(sectionPos);
        DataLayer copied = existing.copy();
        put(sectionPos, copied);
        return copied;
    }

    /**
     * Marks all live buckets immutable and returns a structural-sharing snapshot safe for
     * lock-free concurrent readers.
     */
    public PersistentLightSectionMap snapshot() {
        if (this.zeroRegion != null && !this.zeroRegion.frozen) {
            this.zeroRegion.frozen = true;
        }
        RegionBucket[] currentBuckets = this.buckets;
        for (int i = 0, len = currentBuckets.length; i < len; i++) {
            RegionBucket b = currentBuckets[i];
            if (b != null && !b.frozen) {
                b.frozen = true;
            }
        }
        long[] clonedKeys = Arrays.copyOf(this.regionKeys, this.regionKeys.length);
        RegionBucket[] clonedBuckets = Arrays.copyOf(currentBuckets, currentBuckets.length);
        PersistentLightSectionMap snap = new PersistentLightSectionMap(
            clonedKeys,
            clonedBuckets,
            this.mask,
            this.maxFill,
            this.nonZeroRegions,
            this.zeroRegion,
            this.totalSize
        );
        // Safe publication fence so lock-free readers see frozen flags and root array contents.
        VarHandle.releaseFence();
        return snap;
    }

    private @Nullable RegionBucket findBucket(long rKey) {
        if (rKey == 0L) {
            return this.zeroRegion;
        }
        long[] keys = this.regionKeys;
        int m = this.mask;
        int slot = mix(rKey) & m;
        long curr;
        while ((curr = keys[slot]) != 0L) {
            if (curr == rKey) {
                return this.buckets[slot];
            }
            slot = (slot + 1) & m;
        }
        return null;
    }

    private RegionBucket getOrCreateMutableBucket(long rKey) {
        if (rKey == 0L) {
            RegionBucket b = this.zeroRegion;
            if (b == null) {
                b = new RegionBucket(INITIAL_BUCKET_CAPACITY);
                this.zeroRegion = b;
            } else if (b.frozen) {
                b = b.mutableCopy();
                this.zeroRegion = b;
            }
            return b;
        }
        long[] keys = this.regionKeys;
        RegionBucket[] tbl = this.buckets;
        int m = this.mask;
        int slot = mix(rKey) & m;
        long curr;
        while ((curr = keys[slot]) != 0L) {
            if (curr == rKey) {
                RegionBucket b = tbl[slot];
                if (b.frozen) {
                    b = b.mutableCopy();
                    tbl[slot] = b;
                }
                return b;
            }
            slot = (slot + 1) & m;
        }
        RegionBucket created = new RegionBucket(INITIAL_BUCKET_CAPACITY);
        keys[slot] = rKey;
        tbl[slot] = created;
        if (++this.nonZeroRegions >= this.maxFill) {
            rehashRoot(keys.length << 1);
        }
        return created;
    }

    private RegionBucket replaceWithMutableBucket(long rKey, RegionBucket existing) {
        RegionBucket mutable = existing.mutableCopy();
        if (rKey == 0L) {
            this.zeroRegion = mutable;
            return mutable;
        }
        long[] keys = this.regionKeys;
        int m = this.mask;
        int slot = mix(rKey) & m;
        while (keys[slot] != rKey) {
            slot = (slot + 1) & m;
        }
        this.buckets[slot] = mutable;
        return mutable;
    }

    private void removeBucket(long rKey) {
        if (rKey == 0L) {
            this.zeroRegion = null;
            return;
        }
        long[] keys = this.regionKeys;
        RegionBucket[] tbl = this.buckets;
        int m = this.mask;
        int pos = mix(rKey) & m;
        long curr;
        while ((curr = keys[pos]) != rKey) {
            if (curr == 0L) {
                return;
            }
            pos = (pos + 1) & m;
        }
        this.nonZeroRegions--;
        int last = pos;
        while (true) {
            pos = (pos + 1) & m;
            curr = keys[pos];
            if (curr == 0L) {
                keys[last] = 0L;
                tbl[last] = null;
                return;
            }
            int slot = mix(curr) & m;
            if (last <= pos ? (last >= slot || slot > pos) : (last >= slot && slot > pos)) {
                keys[last] = curr;
                tbl[last] = tbl[pos];
                last = pos;
            }
        }
    }

    private void rehashRoot(int newCap) {
        long[] oldKeys = this.regionKeys;
        RegionBucket[] oldBuckets = this.buckets;
        long[] newKeys = new long[newCap];
        RegionBucket[] newBuckets = new RegionBucket[newCap];
        int newMask = newCap - 1;
        for (int i = 0; i < oldKeys.length; i++) {
            long k = oldKeys[i];
            if (k != 0L) {
                int slot = mix(k) & newMask;
                while (newKeys[slot] != 0L) {
                    slot = (slot + 1) & newMask;
                }
                newKeys[slot] = k;
                newBuckets[slot] = oldBuckets[i];
            }
        }
        this.regionKeys = newKeys;
        this.buckets = newBuckets;
        this.mask = newMask;
        this.maxFill = maxFill(newCap);
    }

    private static int mix(long key) {
        return (int) HashCommon.mix(key);
    }

    private static int maxFill(int capacity) {
        return (capacity * 5) >>> 3;
    }

    private static final class RegionBucket {
        private long[] keys;
        private DataLayer[] values;
        private int mask;
        private int maxFill;
        private int nonZeroSize;
        private boolean hasZeroKey;
        private @Nullable DataLayer zeroValue;
        private boolean frozen;

        RegionBucket(int capacity) {
            this.keys = new long[capacity];
            this.values = new DataLayer[capacity];
            this.mask = capacity - 1;
            this.maxFill = maxFill(capacity);
        }

        private RegionBucket(
            long[] keys,
            DataLayer[] values,
            int mask,
            int maxFill,
            int nonZeroSize,
            boolean hasZeroKey,
            @Nullable DataLayer zeroValue
        ) {
            this.keys = keys;
            this.values = values;
            this.mask = mask;
            this.maxFill = maxFill;
            this.nonZeroSize = nonZeroSize;
            this.hasZeroKey = hasZeroKey;
            this.zeroValue = zeroValue;
        }

        RegionBucket mutableCopy() {
            return new RegionBucket(
                Arrays.copyOf(this.keys, this.keys.length),
                Arrays.copyOf(this.values, this.values.length),
                this.mask,
                this.maxFill,
                this.nonZeroSize,
                this.hasZeroKey,
                this.zeroValue
            );
        }

        boolean isEmpty() {
            return !this.hasZeroKey && this.nonZeroSize == 0;
        }

        boolean containsKey(long key) {
            return get(key) != null;
        }

        @Nullable DataLayer get(long key) {
            if (key == 0L) {
                return this.hasZeroKey ? this.zeroValue : null;
            }
            long[] k = this.keys;
            int m = this.mask;
            int slot = mix(key) & m;
            long curr;
            while ((curr = k[slot]) != 0L) {
                if (curr == key) {
                    return this.values[slot];
                }
                slot = (slot + 1) & m;
            }
            return null;
        }

        @Nullable DataLayer put(long key, DataLayer value) {
            if (key == 0L) {
                DataLayer prev = this.zeroValue;
                this.zeroValue = value;
                this.hasZeroKey = true;
                return prev;
            }
            long[] k = this.keys;
            DataLayer[] v = this.values;
            int m = this.mask;
            int slot = mix(key) & m;
            long curr;
            while ((curr = k[slot]) != 0L) {
                if (curr == key) {
                    DataLayer prev = v[slot];
                    v[slot] = value;
                    return prev;
                }
                slot = (slot + 1) & m;
            }
            k[slot] = key;
            v[slot] = value;
            if (++this.nonZeroSize >= this.maxFill) {
                rehash(k.length << 1);
            }
            return null;
        }

        @Nullable DataLayer remove(long key) {
            if (key == 0L) {
                if (!this.hasZeroKey) {
                    return null;
                }
                DataLayer prev = this.zeroValue;
                this.zeroValue = null;
                this.hasZeroKey = false;
                return prev;
            }
            long[] k = this.keys;
            DataLayer[] v = this.values;
            int m = this.mask;
            int pos = mix(key) & m;
            long curr;
            while ((curr = k[pos]) != key) {
                if (curr == 0L) {
                    return null;
                }
                pos = (pos + 1) & m;
            }
            DataLayer prev = v[pos];
            this.nonZeroSize--;
            int last = pos;
            while (true) {
                pos = (pos + 1) & m;
                curr = k[pos];
                if (curr == 0L) {
                    k[last] = 0L;
                    v[last] = null;
                    return prev;
                }
                int slot = mix(curr) & m;
                if (last <= pos ? (last >= slot || slot > pos) : (last >= slot && slot > pos)) {
                    k[last] = curr;
                    v[last] = v[pos];
                    last = pos;
                }
            }
        }

        private void rehash(int newCap) {
            long[] oldKeys = this.keys;
            DataLayer[] oldVals = this.values;
            long[] newKeys = new long[newCap];
            DataLayer[] newVals = new DataLayer[newCap];
            int newMask = newCap - 1;
            for (int i = 0; i < oldKeys.length; i++) {
                long key = oldKeys[i];
                if (key != 0L) {
                    int slot = mix(key) & newMask;
                    while (newKeys[slot] != 0L) {
                        slot = (slot + 1) & newMask;
                    }
                    newKeys[slot] = key;
                    newVals[slot] = oldVals[i];
                }
            }
            this.keys = newKeys;
            this.values = newVals;
            this.mask = newMask;
            this.maxFill = maxFill(newCap);
        }
    }
}
