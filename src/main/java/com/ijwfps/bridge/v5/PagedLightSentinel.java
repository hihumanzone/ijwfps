package com.ijwfps.bridge.v5;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Shared zero-entry sentinel map passed to vanilla {@code BlockDataLayerStorageMap} and
 * {@code SkyDataLayerStorageMap} constructors during {@code O(1)} COW snapshot creation
 * ({@code V5-RFC-003}), preventing wasted {@code Long2ObjectOpenHashMap} backing array allocations
 * on every {@code swapSectionMap()}.
 */
public final class PagedLightSentinel {
    public static final Long2ObjectOpenHashMap<DataLayer> EMPTY_SNAPSHOT_MAP = new Long2ObjectOpenHashMap<>(0);

    private PagedLightSentinel() {}
}
