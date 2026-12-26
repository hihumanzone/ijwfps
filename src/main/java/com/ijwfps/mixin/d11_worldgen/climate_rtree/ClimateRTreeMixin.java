package com.ijwfps.mixin.d11_worldgen.climate_rtree;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the per-query {@code long[7]} heap allocation from {@code TargetPoint#toParameterArray()}
 * inside {@code Climate$RTree#search} by populating a static thread-local 7-element scratch array.
 */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree")
public abstract class ClimateRTreeMixin {
    @Unique
    private static final ThreadLocal<long[]> IJWFPS_PARAM_SCRATCH = ThreadLocal.withInitial(() -> new long[7]);

    @Redirect(
            method = "search",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/world/level/biome/Climate$TargetPoint;toParameterArray()[J"))
    private long[] ijwfps$reuseParameterArray(Climate.TargetPoint target) {
        long[] params = IJWFPS_PARAM_SCRATCH.get();
        params[0] = target.temperature();
        params[1] = target.humidity();
        params[2] = target.continentalness();
        params[3] = target.erosion();
        params[4] = target.depth();
        params[5] = target.weirdness();
        params[6] = 0L;
        return params;
    }
}
