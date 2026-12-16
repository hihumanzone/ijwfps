package com.ijwfps.core.light;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * 8x8 chunk super-region persistent {@code long -> int} map replacing
 * {@code SkyLightSectionStorage$SkyDataLayerStorageMap.topSections} clones on every light swap
 * ({@code V3-D1}).
 */
public final class PersistentTopSectionsMap {
    private static final int INITIAL_ROOT_CAPACITY = 16;
    private static final int INITIAL_BUCKET_CAPACITY = 16;

    private long[] regionKeys;
    private TopBucket[] buckets;
    private int mask;
    private int maxFill;
    private int nonZeroRegions;
    private @Nullable TopBucket zeroRegion;
    private int defaultReturnValue;

    public PersistentTopSectionsMap(int defaultReturnValue) {
        this.regionKeys = new long[INITIAL_ROOT_CAPACITY];
        this.buckets = new TopBucket[INITIAL_ROOT_CAPACITY];
        this.mask = INITIAL_ROOT_CAPACITY - 1;
        this.maxFill = maxFill(INITIAL_ROOT_CAPACITY);
        this.defaultReturnValue = defaultReturnValue;
    }

    private PersistentTopSectionsMap(
        long[] regionKeys,
        TopBucket[] buckets,
        int mask,
        int maxFill,
        int nonZeroRegions,
        @Nullable TopBucket zeroRegion,
        int defaultReturnValue
    ) {
        this.regionKeys = regionKeys;
        this.buckets = buckets;
        this.mask = mask;
        this.maxFill = maxFill;
        this.nonZeroRegions = nonZeroRegions;
        this.zeroRegion = zeroRegion;
        this.defaultReturnValue = defaultReturnValue;
    }

    public static PersistentTopSectionsMap fromFastutil(
        @Nullable Long2IntOpenHashMap source,
        int defaultReturnValue
    ) {
        PersistentTopSectionsMap copy = new PersistentTopSectionsMap(defaultReturnValue);
        if (source != null && !source.isEmpty()) {
            for (Long2IntMap.Entry entry : source.long2IntEntrySet()) {
                copy.put(entry.getLongKey(), entry.getIntValue());
            }
        }
        return copy;
    }

    public int defaultReturnValue() {
        return this.defaultReturnValue;
    }

    public void defaultReturnValue(int value) {
        this.defaultReturnValue = value;
    }

    public int get(long zeroNodePos) {
        TopBucket bucket = findBucket(PersistentLightSectionMap.regionKey(zeroNodePos));
        return bucket != null ? bucket.get(zeroNodePos, this.defaultReturnValue) : this.defaultReturnValue;
    }

    public int put(long zeroNodePos, int value) {
        long rKey = PersistentLightSectionMap.regionKey(zeroNodePos);
        TopBucket bucket = getOrCreateMutableBucket(rKey);
        return bucket.put(zeroNodePos, value, this.defaultReturnValue);
    }

    public int remove(long zeroNodePos) {
        long rKey = PersistentLightSectionMap.regionKey(zeroNodePos);
        TopBucket bucket = findBucket(rKey);
        if (bucket == null) {
            return this.defaultReturnValue;
        }
        if (bucket.frozen) {
            if (!bucket.containsKey(zeroNodePos)) {
                return this.defaultReturnValue;
            }
            bucket = replaceWithMutableBucket(rKey, bucket);
        }
        int prev = bucket.remove(zeroNodePos, this.defaultReturnValue);
        if (bucket.isEmpty()) {
            removeBucket(rKey);
        }
        return prev;
    }

    public PersistentTopSectionsMap snapshot() {
        if (this.zeroRegion != null && !this.zeroRegion.frozen) {
            this.zeroRegion.frozen = true;
        }
        TopBucket[] currentBuckets = this.buckets;
        for (int i = 0, len = currentBuckets.length; i < len; i++) {
            TopBucket b = currentBuckets[i];
            if (b != null && !b.frozen) {
                b.frozen = true;
            }
        }
        long[] clonedKeys = Arrays.copyOf(this.regionKeys, this.regionKeys.length);
        TopBucket[] clonedBuckets = Arrays.copyOf(currentBuckets, currentBuckets.length);
        PersistentTopSectionsMap snap = new PersistentTopSectionsMap(
            clonedKeys,
            clonedBuckets,
            this.mask,
            this.maxFill,
            this.nonZeroRegions,
            this.zeroRegion,
            this.defaultReturnValue
        );
        VarHandle.releaseFence();
        return snap;
    }

    private @Nullable TopBucket findBucket(long rKey) {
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

    private TopBucket getOrCreateMutableBucket(long rKey) {
        if (rKey == 0L) {
            TopBucket b = this.zeroRegion;
            if (b == null) {
                b = new TopBucket(INITIAL_BUCKET_CAPACITY);
                this.zeroRegion = b;
            } else if (b.frozen) {
                b = b.mutableCopy();
                this.zeroRegion = b;
            }
            return b;
        }
        long[] keys = this.regionKeys;
        TopBucket[] tbl = this.buckets;
        int m = this.mask;
        int slot = mix(rKey) & m;
        long curr;
        while ((curr = keys[slot]) != 0L) {
            if (curr == rKey) {
                TopBucket b = tbl[slot];
                if (b.frozen) {
                    b = b.mutableCopy();
                    tbl[slot] = b;
                }
                return b;
            }
            slot = (slot + 1) & m;
        }
        TopBucket created = new TopBucket(INITIAL_BUCKET_CAPACITY);
        keys[slot] = rKey;
        tbl[slot] = created;
        if (++this.nonZeroRegions >= this.maxFill) {
            rehashRoot(keys.length << 1);
        }
        return created;
    }

    private TopBucket replaceWithMutableBucket(long rKey, TopBucket existing) {
        TopBucket mutable = existing.mutableCopy();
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
        TopBucket[] tbl = this.buckets;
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
        TopBucket[] oldBuckets = this.buckets;
        long[] newKeys = new long[newCap];
        TopBucket[] newBuckets = new TopBucket[newCap];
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

    private static final class TopBucket {
        private long[] keys;
        private int[] values;
        private int mask;
        private int maxFill;
        private int nonZeroSize;
        private boolean hasZeroKey;
        private int zeroValue;
        private boolean frozen;

        TopBucket(int capacity) {
            this.keys = new long[capacity];
            this.values = new int[capacity];
            this.mask = capacity - 1;
            this.maxFill = maxFill(capacity);
        }

        private TopBucket(
            long[] keys,
            int[] values,
            int mask,
            int maxFill,
            int nonZeroSize,
            boolean hasZeroKey,
            int zeroValue
        ) {
            this.keys = keys;
            this.values = values;
            this.mask = mask;
            this.maxFill = maxFill;
            this.nonZeroSize = nonZeroSize;
            this.hasZeroKey = hasZeroKey;
            this.zeroValue = zeroValue;
        }

        TopBucket mutableCopy() {
            return new TopBucket(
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
            if (key == 0L) {
                return this.hasZeroKey;
            }
            long[] k = this.keys;
            int m = this.mask;
            int slot = mix(key) & m;
            long curr;
            while ((curr = k[slot]) != 0L) {
                if (curr == key) {
                    return true;
                }
                slot = (slot + 1) & m;
            }
            return false;
        }

        int get(long key, int def) {
            if (key == 0L) {
                return this.hasZeroKey ? this.zeroValue : def;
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
            return def;
        }

        int put(long key, int value, int def) {
            if (key == 0L) {
                int prev = this.hasZeroKey ? this.zeroValue : def;
                this.zeroValue = value;
                this.hasZeroKey = true;
                return prev;
            }
            long[] k = this.keys;
            int[] v = this.values;
            int m = this.mask;
            int slot = mix(key) & m;
            long curr;
            while ((curr = k[slot]) != 0L) {
                if (curr == key) {
                    int prev = v[slot];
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
            return def;
        }

        int remove(long key, int def) {
            if (key == 0L) {
                if (!this.hasZeroKey) {
                    return def;
                }
                int prev = this.zeroValue;
                this.zeroValue = 0;
                this.hasZeroKey = false;
                return prev;
            }
            long[] k = this.keys;
            int[] v = this.values;
            int m = this.mask;
            int pos = mix(key) & m;
            long curr;
            while ((curr = k[pos]) != key) {
                if (curr == 0L) {
                    return def;
                }
                pos = (pos + 1) & m;
            }
            int prev = v[pos];
            this.nonZeroSize--;
            int last = pos;
            while (true) {
                pos = (pos + 1) & m;
                curr = k[pos];
                if (curr == 0L) {
                    k[last] = 0L;
                    v[last] = 0;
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
            int[] oldVals = this.values;
            long[] newKeys = new long[newCap];
            int[] newVals = new int[newCap];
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
