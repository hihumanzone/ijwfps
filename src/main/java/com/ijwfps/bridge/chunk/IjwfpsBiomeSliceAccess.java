package com.ijwfps.bridge.chunk;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * Fast uniform-section query interface mixed onto Sodium's {@code LevelBiomeSlice}.
 */
public interface IjwfpsBiomeSliceAccess {
    @Nullable
    Holder<Biome> ijwfps$singleGlobalBiome();

    boolean ijwfps$isUniformPlaneY(int sectionY);

    int ijwfps$blockY();

    void ijwfps$setBlendRadius(int blendRadius);
}
