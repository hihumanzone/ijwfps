package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.noise.PerlinTables;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces {@link PerlinNoise#addToVolume} with Y/Z table hoisting and flattened gradient LUTs.
 */
@Mixin(PerlinNoise.class)
public abstract class PerlinNoiseMixin {
    /**
     * @author IJWFPS
     * @reason Eliminate per-volume CallbackInfo allocation and hoist Perlin gradient table lookup.
     */
    @Overwrite
    public void addToVolume(
            DensityBuffer buffer,
            DensityVolume volume,
            double horizontalScale,
            double verticalScale,
            float factor
    ) {
        GradientNoiseAccessor acc = (GradientNoiseAccessor) (Object) this;
        PerlinTables.addToVolume(
                acc.ijwfps$perms(),
                acc.ijwfps$offsetX(),
                acc.ijwfps$offsetY(),
                acc.ijwfps$offsetZ(),
                buffer,
                volume,
                horizontalScale,
                verticalScale,
                factor
        );
    }
}
