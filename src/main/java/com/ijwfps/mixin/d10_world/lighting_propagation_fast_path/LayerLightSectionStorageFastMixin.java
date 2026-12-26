package com.ijwfps.mixin.d10_world.lighting_propagation_fast_path;

import com.ijwfps.bridge.server.IjwfpsLightStorageAccess;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches the last writable section (COW-safe) and last interior affected section in
 * {@link LayerLightSectionStorage}, eliminating per-update {@code LongConsumer} lambda allocations
 * and redundant 8-corner {@code LongOpenHashSet.add} probes on interior voxels (RFC-028).
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageFastMixin<M extends DataLayerStorageMap<M>>
        implements IjwfpsLightStorageAccess {
    @Shadow
    @Final
    protected M updatingSectionData;

    @Shadow
    @Final
    protected LongSet changedSections;

    @Shadow
    @Final
    protected LongSet sectionsAffectedByLightUpdates;

    @Shadow
    protected abstract @Nullable DataLayer getDataLayer(long sectionPos, boolean cached);

    @Unique
    private long ijwfps$lastWritableSection;

    @Unique
    private @Nullable DataLayer ijwfps$lastWritableLayer;

    @Unique
    private long ijwfps$lastAffectedSection;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initLightStorageCache(CallbackInfo ci) {
        this.ijwfps$lastWritableSection = Long.MAX_VALUE;
        this.ijwfps$lastAffectedSection = Long.MAX_VALUE;
    }

    @Override
    public @Nullable DataLayer ijwfps$getUpdatingLayer(long sectionPos) {
        if (sectionPos == this.ijwfps$lastWritableSection) {
            return this.ijwfps$lastWritableLayer;
        }
        return this.getDataLayer(sectionPos, true);
    }

    @Override
    public @Nullable DataLayer ijwfps$getWritableLayer(long sectionPos) {
        if (sectionPos == this.ijwfps$lastWritableSection) {
            return this.ijwfps$lastWritableLayer;
        }
        DataLayer layer;
        if (this.changedSections.add(sectionPos)) {
            layer = this.updatingSectionData.copyDataLayer(sectionPos);
        } else {
            layer = this.getDataLayer(sectionPos, true);
        }
        if (layer != null) {
            this.ijwfps$lastWritableSection = sectionPos;
            this.ijwfps$lastWritableLayer = layer;
        }
        return layer;
    }

    @Override
    public void ijwfps$markBlockAffected(long sectionPos, int localX, int localY, int localZ) {
        if (localX > 0 && localX < 15 && localY > 0 && localY < 15 && localZ > 0 && localZ < 15) {
            if (sectionPos != this.ijwfps$lastAffectedSection) {
                this.sectionsAffectedByLightUpdates.add(sectionPos);
                this.ijwfps$lastAffectedSection = sectionPos;
            }
            return;
        }
        int sx = SectionPos.x(sectionPos);
        int sy = SectionPos.y(sectionPos);
        int sz = SectionPos.z(sectionPos);
        int minDx = localX == 0 ? -1 : 0;
        int maxDx = localX == 15 ? 1 : 0;
        int minDy = localY == 0 ? -1 : 0;
        int maxDy = localY == 15 ? 1 : 0;
        int minDz = localZ == 0 ? -1 : 0;
        int maxDz = localZ == 15 ? 1 : 0;
        LongSet affected = this.sectionsAffectedByLightUpdates;
        for (int dy = minDy; dy <= maxDy; dy++) {
            for (int dz = minDz; dz <= maxDz; dz++) {
                for (int dx = minDx; dx <= maxDx; dx++) {
                    affected.add(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
                }
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Reuse COW-verified writable DataLayer and avoid 8x LongOpenHashSet.add + LongConsumer on interior voxels.
     */
    @Overwrite
    protected void setStoredLevel(long blockPos, int level) {
        long sectionPos = SectionPos.blockToSection(blockPos);
        DataLayer layer = this.ijwfps$getWritableLayer(sectionPos);
        if (layer == null) {
            return;
        }
        int lx = SectionPos.sectionRelative(BlockPos.getX(blockPos));
        int ly = SectionPos.sectionRelative(BlockPos.getY(blockPos));
        int lz = SectionPos.sectionRelative(BlockPos.getZ(blockPos));
        layer.set(lx, ly, lz, level);
        this.ijwfps$markBlockAffected(sectionPos, lx, ly, lz);
    }

    @Inject(method = "swapSectionMap", at = @At("HEAD"))
    private void ijwfps$resetCachesOnSwap(CallbackInfo ci) {
        this.ijwfps$lastWritableSection = Long.MAX_VALUE;
        this.ijwfps$lastWritableLayer = null;
        this.ijwfps$lastAffectedSection = Long.MAX_VALUE;
    }

    @Inject(method = "markNewInconsistencies", at = @At("HEAD"))
    private void ijwfps$resetWritableOnInconsistencies(LightEngine<M, ?> engine, CallbackInfo ci) {
        this.ijwfps$lastWritableSection = Long.MAX_VALUE;
        this.ijwfps$lastWritableLayer = null;
    }

    @Inject(method = "initializeSection", at = @At("HEAD"))
    private void ijwfps$resetWritableOnInit(long sectionPos, CallbackInfo ci) {
        this.ijwfps$lastWritableSection = Long.MAX_VALUE;
        this.ijwfps$lastWritableLayer = null;
    }

    @Inject(method = "getDataLayerToWrite", at = @At("RETURN"))
    private void ijwfps$resetWritableOnDirectWrite(long sectionPos, CallbackInfoReturnable<DataLayer> cir) {
        if (sectionPos == this.ijwfps$lastWritableSection) {
            this.ijwfps$lastWritableLayer = cir.getReturnValue();
        }
    }
}
