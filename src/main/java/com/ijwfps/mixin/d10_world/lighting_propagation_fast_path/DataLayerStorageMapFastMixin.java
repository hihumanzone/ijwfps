package com.ijwfps.mixin.d10_world.lighting_propagation_fast_path;

import com.ijwfps.bridge.v5.IjwfpsPagedLightMapAccess;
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
 * Replaces the 2-element heap-array MRU cache ({@code long[2]} + {@code DataLayer[2]} + shift loop)
 * in {@link DataLayerStorageMap} with 4 inline L1 scalar fields while composing cleanly with
 * {@code V5-RFC-003} ({@link IjwfpsPagedLightMapAccess}) when enabled (RFC-028).
 */
@Mixin(DataLayerStorageMap.class)
public abstract class DataLayerStorageMapFastMixin<M extends DataLayerStorageMap<M>> {
    @Shadow
    private boolean cacheEnabled;

    @Shadow
    @Final
    protected Long2ObjectOpenHashMap<DataLayer> map;

    @Unique
    private long ijwfps$key0 = Long.MAX_VALUE;

    @Unique
    private long ijwfps$key1 = Long.MAX_VALUE;

    @Unique
    private @Nullable DataLayer ijwfps$layer0;

    @Unique
    private @Nullable DataLayer ijwfps$layer1;

    /**
     * @author IJWFPS
     * @reason Inline 2-slot scalar MRU lookup avoiding heap array dereferences, bounds checks, and loops.
     */
    @Overwrite
    public @Nullable DataLayer getLayer(long sectionPos) {
        if (this.cacheEnabled) {
            if (sectionPos == this.ijwfps$key0) {
                return this.ijwfps$layer0;
            }
            if (sectionPos == this.ijwfps$key1) {
                return this.ijwfps$layer1;
            }
        }
        DataLayer layer = (this instanceof IjwfpsPagedLightMapAccess paged && paged.ijwfps$isPagedActive())
                ? paged.ijwfps$getPagedLayer(sectionPos)
                : this.map.get(sectionPos);
        if (layer != null && this.cacheEnabled) {
            this.ijwfps$key1 = this.ijwfps$key0;
            this.ijwfps$layer1 = this.ijwfps$layer0;
            this.ijwfps$key0 = sectionPos;
            this.ijwfps$layer0 = layer;
        }
        return layer;
    }

    /**
     * @author IJWFPS
     * @reason Clear inline scalar MRU cache fields directly without looping over unused arrays.
     */
    @Overwrite
    public void clearCache() {
        this.ijwfps$key0 = Long.MAX_VALUE;
        this.ijwfps$key1 = Long.MAX_VALUE;
        this.ijwfps$layer0 = null;
        this.ijwfps$layer1 = null;
    }
}
