package com.ijwfps.mixin.d10_world.incremental_paged_light;

import com.ijwfps.bridge.v5.IjwfpsPagedLightMapAccess;
import com.ijwfps.bridge.v5.PagedLightSentinel;
import com.ijwfps.core.v5.PagedCowLongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Objects;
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
 * Replaces flat {@link Long2ObjectOpenHashMap} storage inside vanilla
 * {@code BlockDataLayerStorageMap} and {@code SkyDataLayerStorageMap} with {@link PagedCowLongMap}
 * so {@code LayerLightSectionStorage.swapSectionMap()} copies {@code O(Delta_regions)} instead of
 * cloning the entire 13,000-entry section map ({@code V5-RFC-003}).
 *
 * <p>Automatically falls back to vanilla {@code this.map} for any unknown third-party subclass of
 * {@link DataLayerStorageMap}.
 */
@Mixin(DataLayerStorageMap.class)
public abstract class DataLayerStorageMapPagedMixin<M extends DataLayerStorageMap<M>>
        implements IjwfpsPagedLightMapAccess {
    @Unique
    private static final String BLOCK_MAP_CLASS =
            "net.minecraft.world.level.lighting.BlockLightSectionStorage$BlockDataLayerStorageMap";

    @Unique
    private static final String SKY_MAP_CLASS =
            "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap";

    @Shadow
    @Final
    protected Long2ObjectOpenHashMap<DataLayer> map;

    @Shadow
    public abstract void clearCache();

    @Unique
    private @Nullable PagedCowLongMap<DataLayer> ijwfps$paged;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initPagedLightStorage(Long2ObjectOpenHashMap<DataLayer> initialMap, CallbackInfo ci) {
        if (initialMap == PagedLightSentinel.EMPTY_SNAPSHOT_MAP) {
            // Snapshot will be installed immediately by BlockLightMapCopyPagedMixin / SkyLightMapCopyPagedMixin.
            return;
        }
        String className = this.getClass().getName();
        if (!BLOCK_MAP_CLASS.equals(className) && !SKY_MAP_CLASS.equals(className)) {
            return;
        }
        if (initialMap == null || initialMap.getClass() != Long2ObjectOpenHashMap.class) {
            return;
        }
        PagedCowLongMap<DataLayer> paged = new PagedCowLongMap<>();
        if (!initialMap.isEmpty()) {
            ObjectIterator<Long2ObjectMap.Entry<DataLayer>> it = Long2ObjectMaps.fastIterator(initialMap);
            while (it.hasNext()) {
                Long2ObjectMap.Entry<DataLayer> e = it.next();
                DataLayer v = e.getValue();
                if (v != null) {
                    paged.put(e.getLongKey(), v);
                }
            }
            initialMap.clear();
        }
        this.ijwfps$paged = paged;
    }

    @Override
    public boolean ijwfps$isPagedActive() {
        return this.ijwfps$paged != null;
    }

    @Override
    public @Nullable DataLayer ijwfps$getPagedLayer(long sectionPos) {
        PagedCowLongMap<DataLayer> paged = this.ijwfps$paged;
        return paged != null ? paged.get(sectionPos) : this.map.get(sectionPos);
    }

    @Override
    public @Nullable PagedCowLongMap<DataLayer> ijwfps$pagedMap() {
        return this.ijwfps$paged;
    }

    @Override
    public void ijwfps$installPagedSnapshot(PagedCowLongMap<DataLayer> snapshot) {
        this.ijwfps$paged = snapshot;
    }

    /**
     * @author IJWFPS
     * @reason Routes copyDataLayer through O(Delta) PagedCowLongMap when active.
     */
    @Overwrite
    public DataLayer copyDataLayer(long sectionPos) {
        PagedCowLongMap<DataLayer> paged = this.ijwfps$paged;
        if (paged != null) {
            DataLayer cur = Objects.requireNonNull(paged.get(sectionPos));
            DataLayer copy = cur.copy();
            paged.put(sectionPos, copy);
            this.clearCache();
            return copy;
        }
        DataLayer copy = this.map.get(sectionPos).copy();
        this.map.put(sectionPos, copy);
        this.clearCache();
        return copy;
    }

    /**
     * @author IJWFPS
     * @reason Routes hasLayer through O(Delta) PagedCowLongMap when active.
     */
    @Overwrite
    public boolean hasLayer(long sectionPos) {
        PagedCowLongMap<DataLayer> paged = this.ijwfps$paged;
        return paged != null ? paged.containsKey(sectionPos) : this.map.containsKey(sectionPos);
    }

    /**
     * @author IJWFPS
     * @reason Routes removeLayer through O(Delta) PagedCowLongMap when active.
     */
    @Overwrite
    public @Nullable DataLayer removeLayer(long sectionPos) {
        PagedCowLongMap<DataLayer> paged = this.ijwfps$paged;
        return paged != null ? paged.remove(sectionPos) : this.map.remove(sectionPos);
    }

    /**
     * @author IJWFPS
     * @reason Routes setLayer through O(Delta) PagedCowLongMap when active.
     */
    @Overwrite
    public void setLayer(long sectionPos, DataLayer layer) {
        PagedCowLongMap<DataLayer> paged = this.ijwfps$paged;
        if (paged != null) {
            paged.put(sectionPos, layer);
        } else {
            this.map.put(sectionPos, layer);
        }
    }
}
