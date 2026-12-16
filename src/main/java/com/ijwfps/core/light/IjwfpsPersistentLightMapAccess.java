package com.ijwfps.core.light;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Internal accessor bridge and shared empty backing instances for {@code DataLayerStorageMap}
 * persistent structural sharing ({@code V3-D1}).
 */
public interface IjwfpsPersistentLightMapAccess {
    Long2ObjectOpenHashMap<DataLayer> EMPTY_DUMMY_LAYERS = new Long2ObjectOpenHashMap<>(0);
    Long2IntOpenHashMap EMPTY_DUMMY_TOP_SECTIONS = new Long2IntOpenHashMap(0);

    PersistentLightSectionMap ijwfps$getPersistentMap();

    void ijwfps$setPersistentMap(PersistentLightSectionMap map);
}
