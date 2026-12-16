package com.ijwfps.mixin.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes raw backing float storage on {@link DensityBuffer} for bounded worker pool recycling
 * ({@code V3-F1}).
 */
@Mixin(DensityBuffer.class)
public interface DensityBufferAccessor {
    @Accessor("values")
    float[] ijwfps$values();
}
