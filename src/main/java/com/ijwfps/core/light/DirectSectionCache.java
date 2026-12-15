package com.ijwfps.core.light;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.Arrays;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * 16-entry power-of-2 direct-mapped cache for {@code DataLayerStorageMap},
 * replacing vanilla's 2-slot array-shifting cache with O(1) bitmasked lookup that
 * also caches missing ({@code null}) section lookups via a valid bitmask.
 */
public final class DirectSectionCache {
    public static final int CACHE_SIZE = 16;
    private static final int MASK = CACHE_SIZE - 1;

    private final long[] keys = new long[CACHE_SIZE];
    private final DataLayer[] values = new DataLayer[CACHE_SIZE];
    private int validMask;

    public DirectSectionCache() {
        clear();
    }

    public static int slot(long sectionKey) {
        return (int) HashCommon.mix(sectionKey) & MASK;
    }

    public boolean hit(long sectionKey, int slot) {
        return (this.validMask & (1 << slot)) != 0 && this.keys[slot] == sectionKey;
    }

    public DataLayer valueAt(int slot) {
        return this.values[slot];
    }

    public DataLayer get(long sectionKey) {
        int idx = slot(sectionKey);
        return hit(sectionKey, idx) ? this.values[idx] : null;
    }

    public void put(long sectionKey, DataLayer layer) {
        int idx = slot(sectionKey);
        this.keys[idx] = sectionKey;
        this.values[idx] = layer;
        this.validMask |= (1 << idx);
    }

    public void invalidate(long sectionKey) {
        int idx = slot(sectionKey);
        if ((this.validMask & (1 << idx)) != 0 && this.keys[idx] == sectionKey) {
            this.validMask &= ~(1 << idx);
            this.values[idx] = null;
        }
    }

    public void clear() {
        this.validMask = 0;
        Arrays.fill(this.values, null);
    }
}
