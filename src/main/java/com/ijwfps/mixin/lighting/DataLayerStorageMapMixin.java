package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.DirectSectionCache;
import com.ijwfps.core.light.IjwfpsPersistentLightMapAccess;
import com.ijwfps.core.light.PersistentLightSectionMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces {@link DataLayerStorageMap}'s 2-slot linear shift cache with a 16-entry
 * direct-mapped bitmasked section cache and backs section storage with 8x8 structural-sharing
 * {@link PersistentLightSectionMap} snapshots ({@code V3-D1}).
 */
@Mixin(DataLayerStorageMap.class)
public abstract class DataLayerStorageMapMixin implements IjwfpsPersistentLightMapAccess {
    @Shadow @Final protected Long2ObjectOpenHashMap<DataLayer> map;
    @Shadow private boolean cacheEnabled;

    @Unique
    private final DirectSectionCache ijwfps$sectionCache = new DirectSectionCache();

    @Unique
    private PersistentLightSectionMap ijwfps$persistentMap;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ijwfps$initPersistentMap(
        Long2ObjectOpenHashMap<DataLayer> initialMap,
        CallbackInfo ci
    ) {
        if (initialMap == EMPTY_DUMMY_LAYERS) {
            this.ijwfps$persistentMap = null;
        } else {
            this.ijwfps$persistentMap = PersistentLightSectionMap.fromFastutil(initialMap);
        }
    }

    @Override
    public PersistentLightSectionMap ijwfps$getPersistentMap() {
        return this.ijwfps$persistentMap;
    }

    @Override
    public void ijwfps$setPersistentMap(PersistentLightSectionMap map) {
        this.ijwfps$persistentMap = map;
    }

    /**
     * @author IJWFPS
     * @reason Checks persistent lighting snapshot or direct-mapped cache without fastutil HashMap (V3-D1).
     */
    @Overwrite
    public boolean hasLayer(long sectionNode) {
        if (this.cacheEnabled) {
            int slot = DirectSectionCache.slot(sectionNode);
            if (this.ijwfps$sectionCache.hit(sectionNode, slot)) {
                return this.ijwfps$sectionCache.valueAt(slot) != null;
            }
        }
        return this.ijwfps$persistentMap.containsKey(sectionNode);
    }

    /**
     * @author IJWFPS
     * @reason 16-entry direct-mapped bitmasked lookup reading persistent snapshot without CallbackInfo.
     */
    @Overwrite
    public @Nullable DataLayer getLayer(long sectionNode) {
        boolean cache = this.cacheEnabled;
        if (cache) {
            int slot = DirectSectionCache.slot(sectionNode);
            if (this.ijwfps$sectionCache.hit(sectionNode, slot)) {
                return this.ijwfps$sectionCache.valueAt(slot);
            }
            DataLayer data = this.ijwfps$persistentMap.get(sectionNode);
            this.ijwfps$sectionCache.put(sectionNode, data);
            return data;
        }
        return this.ijwfps$persistentMap.get(sectionNode);
    }

    /**
     * @author IJWFPS
     * @reason Structural-sharing DataLayer copy-on-write without fastutil HashMap resize/clone (V3-D1).
     */
    @Overwrite
    public DataLayer copyDataLayer(long sectionNode) {
        DataLayer newDataLayer = this.ijwfps$persistentMap.copyDataLayer(sectionNode);
        this.clearCache();
        return newDataLayer;
    }

    /**
     * @author IJWFPS
     * @reason Stores layer in persistent map and keeps 16-slot cache synchronized (V3-D1).
     */
    @Overwrite
    public void setLayer(long sectionNode, DataLayer layer) {
        this.ijwfps$persistentMap.put(sectionNode, layer);
        if (this.cacheEnabled) {
            this.ijwfps$sectionCache.put(sectionNode, layer);
        }
    }

    /**
     * @author IJWFPS
     * @reason Removes layer from persistent map and invalidates 16-slot cache (V3-D1).
     */
    @Overwrite
    public @Nullable DataLayer removeLayer(long sectionNode) {
        DataLayer removed = this.ijwfps$persistentMap.remove(sectionNode);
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
