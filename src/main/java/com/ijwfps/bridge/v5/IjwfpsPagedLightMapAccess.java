package com.ijwfps.bridge.v5;

import com.ijwfps.core.v5.PagedCowLongMap;
import net.minecraft.world.level.chunk.DataLayer;
import org.jspecify.annotations.Nullable;

/**
 * Layer-2 duck bridge linking {@code DataLayerStorageMapFastMixin} (V4 inline scalar MRU) with
 * {@code DataLayerStorageMapPagedMixin} ({@code V5-RFC-003} COW paged storage) cleanly so both
 * features compose and remain independently toggleable.
 */
public interface IjwfpsPagedLightMapAccess {
    boolean ijwfps$isPagedActive();

    @Nullable
    DataLayer ijwfps$getPagedLayer(long sectionPos);

    @Nullable
    PagedCowLongMap<DataLayer> ijwfps$pagedMap();

    void ijwfps$installPagedSnapshot(PagedCowLongMap<DataLayer> snapshot);
}
