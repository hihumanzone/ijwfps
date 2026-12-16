package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.IjwfpsPersistentLightMapAccess;
import net.minecraft.world.level.lighting.BlockLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces full {@code Long2ObjectOpenHashMap.clone()} in {@link BlockLightSectionStorage.BlockDataLayerStorageMap#copy()}
 * with O(dirty 8x8 regions) structural-sharing snapshot ({@code V3-D1}).
 */
@Mixin(BlockLightSectionStorage.BlockDataLayerStorageMap.class)
public abstract class BlockDataLayerStorageMapMixin {
    /**
     * @author IJWFPS
     * @reason Structural-sharing light map snapshot (V3-D1).
     */
    @Overwrite
    public BlockLightSectionStorage.BlockDataLayerStorageMap copy() {
        BlockLightSectionStorage.BlockDataLayerStorageMap snapshot =
            new BlockLightSectionStorage.BlockDataLayerStorageMap(IjwfpsPersistentLightMapAccess.EMPTY_DUMMY_LAYERS);
        ((IjwfpsPersistentLightMapAccess) (Object) snapshot).ijwfps$setPersistentMap(
            ((IjwfpsPersistentLightMapAccess) (Object) this).ijwfps$getPersistentMap().snapshot()
        );
        return snapshot;
    }
}
