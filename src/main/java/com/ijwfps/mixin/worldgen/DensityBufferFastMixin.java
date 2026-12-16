package com.ijwfps.mixin.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Marker mixin rewritten via ASM in {@code IjwfpsMixinPlugin.postApply} to allow
 * {@code DensityBuffer(int)} to acquire a bounded pooled backing {@code float[]} when prepared on a
 * chunk worker thread ({@code V3-F1}).
 */
@Mixin(DensityBuffer.class)
public abstract class DensityBufferFastMixin {}
