package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces {@code Math.floorMod(rval >> 24, 1024)} in {@link BiomeManager#getFiddle(long)} with
 * bitmask {@code (rval >> 24) & 1023L}, which is bit-exact for all 64-bit signed longs (RFC-035,
 * FUTURE_IDEAS #1).
 */
@Mixin(BiomeManager.class)
public abstract class BiomeManagerFiddleFastMixin {
    /**
     * @author IJWFPS
     * @reason Bit-exact power-of-2 floorMod replacement avoiding signed division in BiomeManager.getFiddle.
     */
    @Overwrite
    public static double getFiddle(long rval) {
        double uniform = (double) ((rval >> 24) & 1023L) / 1024.0;
        return (uniform - 0.5) * 0.9;
    }
}
