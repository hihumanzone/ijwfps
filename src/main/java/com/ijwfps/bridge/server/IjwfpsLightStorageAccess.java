package com.ijwfps.bridge.server;

import net.minecraft.world.level.chunk.DataLayer;
import org.jspecify.annotations.Nullable;

/**
 * Bridge exposing interior-fast-path storage helpers on
 * {@link net.minecraft.world.level.lighting.LayerLightSectionStorage} for
 * {@link net.minecraft.world.level.lighting.BlockLightEngine} and
 * {@link net.minecraft.world.level.lighting.SkyLightEngine} (RFC-028).
 */
public interface IjwfpsLightStorageAccess {
    @Nullable
    DataLayer ijwfps$getUpdatingLayer(long sectionPos);

    @Nullable
    DataLayer ijwfps$getWritableLayer(long sectionPos);

    void ijwfps$markBlockAffected(long sectionPos, int localX, int localY, int localZ);
}
