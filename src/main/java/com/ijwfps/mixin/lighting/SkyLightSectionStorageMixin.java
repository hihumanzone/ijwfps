package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.IjwfpsSkyTopSectionsAccess;
import com.ijwfps.core.light.PersistentTopSectionsMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Routes {@link SkyLightSectionStorage}'s {@code topSections} reads and mutations through
 * {@link PersistentTopSectionsMap} so sky light snapshots share unmodified 8x8 regions ({@code V3-D1}).
 */
@Mixin(SkyLightSectionStorage.class)
public abstract class SkyLightSectionStorageMixin
    extends LayerLightSectionStorage<SkyLightSectionStorage.SkyDataLayerStorageMap> {

    protected SkyLightSectionStorageMixin(LightChunkGetter chunkSource) {
        super(LightLayer.SKY, chunkSource, null);
    }

    @Shadow
    private static DataLayer repeatFirstLayer(DataLayer source) {
        throw new AssertionError();
    }

    @Shadow
    protected abstract boolean hasLightDataAtOrBelow(int y);

    /**
     * @author IJWFPS
     * @reason Reads structural-sharing PersistentTopSectionsMap instead of fastutil HashMap (V3-D1).
     */
    @Overwrite
    protected int getLightValue(long blockPos, boolean useUpdating) {
        long sectionPos = SectionPos.blockToSection(blockPos);
        int sectionY = SectionPos.y(sectionPos);
        SkyLightSectionStorage.SkyDataLayerStorageMap data =
            useUpdating ? this.updatingSectionData : this.visibleSectionData;
        IjwfpsSkyTopSectionsAccess access = (IjwfpsSkyTopSectionsAccess) (Object) data;
        int topSection = access.ijwfps$getPersistentTopSections().get(SectionPos.getZeroNode(sectionPos));
        if (topSection != access.ijwfps$getCurrentLowestY() && sectionY < topSection) {
            DataLayer layer = this.getDataLayer(data, sectionPos);
            if (layer == null) {
                blockPos = BlockPos.getFlatIndex(blockPos);
                while (layer == null) {
                    sectionY++;
                    if (sectionY >= topSection) {
                        return 15;
                    }
                    sectionPos = SectionPos.offset(sectionPos, Direction.UP);
                    layer = this.getDataLayer(data, sectionPos);
                }
            }
            return layer.get(
                SectionPos.sectionRelative(BlockPos.getX(blockPos)),
                SectionPos.sectionRelative(BlockPos.getY(blockPos)),
                SectionPos.sectionRelative(BlockPos.getZ(blockPos))
            );
        } else {
            return useUpdating && !this.lightOnInSection(sectionPos) ? 0 : 15;
        }
    }

    /**
     * @author IJWFPS
     * @reason Updates structural-sharing PersistentTopSectionsMap on section add (V3-D1).
     */
    @Overwrite
    protected void onNodeAdded(long sectionPos) {
        int y = SectionPos.y(sectionPos);
        IjwfpsSkyTopSectionsAccess updating = (IjwfpsSkyTopSectionsAccess) (Object) this.updatingSectionData;
        PersistentTopSectionsMap topSections = updating.ijwfps$getPersistentTopSections();
        if (updating.ijwfps$getCurrentLowestY() > y) {
            updating.ijwfps$setCurrentLowestY(y);
            topSections.defaultReturnValue(y);
        }
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        int currentTop = topSections.get(zeroNode);
        if (currentTop < y + 1) {
            topSections.put(zeroNode, y + 1);
        }
    }

    /**
     * @author IJWFPS
     * @reason Updates structural-sharing PersistentTopSectionsMap on section removal (V3-D1).
     */
    @Overwrite
    protected void onNodeRemoved(long sectionPos) {
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        int y = SectionPos.y(sectionPos);
        PersistentTopSectionsMap topSections =
            ((IjwfpsSkyTopSectionsAccess) (Object) this.updatingSectionData).ijwfps$getPersistentTopSections();
        if (topSections.get(zeroNode) == y + 1) {
            long cursor = sectionPos;
            while (!this.storingLightForSection(cursor) && this.hasLightDataAtOrBelow(y)) {
                y--;
                cursor = SectionPos.offset(cursor, Direction.DOWN);
            }
            if (this.storingLightForSection(cursor)) {
                topSections.put(zeroNode, y + 1);
            } else {
                topSections.remove(zeroNode);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Reads structural-sharing PersistentTopSectionsMap when creating sky light section (V3-D1).
     */
    @Overwrite
    protected DataLayer createDataLayer(long sectionPos) {
        DataLayer queued = this.queuedSections.get(sectionPos);
        if (queued != null) {
            return queued;
        }
        IjwfpsSkyTopSectionsAccess updating = (IjwfpsSkyTopSectionsAccess) (Object) this.updatingSectionData;
        int topSection = updating.ijwfps$getPersistentTopSections().get(SectionPos.getZeroNode(sectionPos));
        if (topSection != updating.ijwfps$getCurrentLowestY() && SectionPos.y(sectionPos) < topSection) {
            long abovePos = SectionPos.offset(sectionPos, Direction.UP);
            DataLayer above;
            while ((above = this.getDataLayer(abovePos, true)) == null) {
                abovePos = SectionPos.offset(abovePos, Direction.UP);
            }
            return repeatFirstLayer(above);
        }
        return this.lightOnInSection(sectionPos) ? new DataLayer(15) : new DataLayer();
    }

    /**
     * @author IJWFPS
     * @reason Reads structural-sharing PersistentTopSectionsMap in isAboveData (V3-D1).
     */
    @Overwrite
    protected boolean isAboveData(long sectionPos) {
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        IjwfpsSkyTopSectionsAccess updating = (IjwfpsSkyTopSectionsAccess) (Object) this.updatingSectionData;
        int topSection = updating.ijwfps$getPersistentTopSections().get(zeroNode);
        return topSection == updating.ijwfps$getCurrentLowestY() || SectionPos.y(sectionPos) >= topSection;
    }

    /**
     * @author IJWFPS
     * @reason Reads structural-sharing PersistentTopSectionsMap in getTopSectionY (V3-D1).
     */
    @Overwrite
    protected int getTopSectionY(long zeroNodePos) {
        return ((IjwfpsSkyTopSectionsAccess) (Object) this.updatingSectionData)
            .ijwfps$getPersistentTopSections()
            .get(zeroNodePos);
    }
}
