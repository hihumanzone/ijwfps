package com.ijwfps.mixin.lighting;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@code invokedynamic LongConsumer} capture in {@link LayerLightSectionStorage#setStoredLevel}
 * and short-circuits interior blocks directly without scanning neighboring section offsets or allocating CallbackInfo.
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin<M extends DataLayerStorageMap<M>> {
    @Shadow @Final protected M updatingSectionData;
    @Shadow @Final protected LongSet changedSections;
    @Shadow @Final protected LongSet sectionsAffectedByLightUpdates;

    @Shadow
    protected abstract DataLayer getDataLayer(long sectionPos, boolean updating);

    /**
     * @author IJWFPS
     * @reason Avoids LongConsumer lambda and neighboring-section scans on interior blocks with zero CallbackInfo.
     */
    @Overwrite
    protected void setStoredLevel(long blockPos, int level) {
        long sectionPos = SectionPos.blockToSection(blockPos);
        DataLayer dataLayer = this.changedSections.add(sectionPos)
                ? this.updatingSectionData.copyDataLayer(sectionPos)
                : this.getDataLayer(sectionPos, true);

        int bx = BlockPos.getX(blockPos);
        int by = BlockPos.getY(blockPos);
        int bz = BlockPos.getZ(blockPos);
        int lx = bx & 15;
        int ly = by & 15;
        int lz = bz & 15;
        dataLayer.set(lx, ly, lz, level);

        if (lx >= 1 && lx <= 14 && ly >= 1 && ly <= 14 && lz >= 1 && lz <= 14) {
            this.sectionsAffectedByLightUpdates.add(sectionPos);
        } else {
            int minSX = (bx - 1) >> 4;
            int maxSX = (bx + 1) >> 4;
            int minSY = (by - 1) >> 4;
            int maxSY = (by + 1) >> 4;
            int minSZ = (bz - 1) >> 4;
            int maxSZ = (bz + 1) >> 4;
            for (int sx = minSX; sx <= maxSX; sx++) {
                for (int sy = minSY; sy <= maxSY; sy++) {
                    for (int sz = minSZ; sz <= maxSZ; sz++) {
                        this.sectionsAffectedByLightUpdates.add(SectionPos.asLong(sx, sy, sz));
                    }
                }
            }
        }
    }
}
