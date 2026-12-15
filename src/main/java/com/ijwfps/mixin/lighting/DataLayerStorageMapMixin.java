package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.DirectSectionCache;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces {@link DataLayerStorageMap}'s 2-slot linear shift cache with a 16-entry
 * direct-mapped bitmasked section cache (including {@code null}-miss caching) with zero {@code CallbackInfo}.
 */
@Mixin(DataLayerStorageMap.class)
public abstract class DataLayerStorageMapMixin {
    @Shadow @Final protected Long2ObjectOpenHashMap<DataLayer> map;
    @Shadow private boolean cacheEnabled;

    @Unique
    private final DirectSectionCache ijwfps$sectionCache = new DirectSectionCache();

    /**
     * @author IJWFPS
     * @reason 16-entry direct-mapped bitmasked lookup caching both hits and null misses without CallbackInfo.
     */
    @Overwrite
    public @Nullable DataLayer getLayer(long sectionNode) {
        boolean cache = this.cacheEnabled;
        if (cache) {
            int slot = DirectSectionCache.slot(sectionNode);
            if (this.ijwfps$sectionCache.hit(sectionNode, slot)) {
                return this.ijwfps$sectionCache.valueAt(slot);
            }
            DataLayer data = this.map.get(sectionNode);
            this.ijwfps$sectionCache.put(sectionNode, data);
            return data;
        }
        return this.map.get(sectionNode);
    }

    /**
     * @author IJWFPS
     * @reason Keeps custom 16-slot cache synchronized without CallbackInfo allocation.
     */
    @Overwrite
    public DataLayer copyDataLayer(long sectionNode) {
        DataLayer newDataLayer = this.map.get(sectionNode).copy();
        this.map.put(sectionNode, newDataLayer);
        this.clearCache();
        return newDataLayer;
    }

    /**
     * @author IJWFPS
     * @reason Keeps custom 16-slot cache synchronized without CallbackInfo allocation.
     */
    @Overwrite
    public void setLayer(long sectionNode, DataLayer layer) {
        this.map.put(sectionNode, layer);
        if (this.cacheEnabled) {
            this.ijwfps$sectionCache.put(sectionNode, layer);
        }
    }

    /**
     * @author IJWFPS
     * @reason Invalidates custom 16-slot cache without CallbackInfo allocation.
     */
    @Overwrite
    public @Nullable DataLayer removeLayer(long sectionNode) {
        DataLayer removed = this.map.remove(sectionNode);
        this.ijwfps$sectionCache.invalidate(sectionNode);
        return removed;
    }

    /**
     * @author IJWFPS
     * @reason Clears custom 16-slot cache without CallbackInfo allocation.
     */
    @Overwrite
    public void clearCache() {
        this.ijwfps$sectionCache.clear();
    }
}
