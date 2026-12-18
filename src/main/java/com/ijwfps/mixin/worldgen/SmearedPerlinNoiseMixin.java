package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.noise.SmearedPerlinFastPath;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces the nested scalar {@code SmearedPerlinNoise#addToVolume} loop with a hoisted Y/Z
 * pre-tabulated fast path directly reading compact {@code byte[256]} permutations.
 */
@Mixin(SmearedPerlinNoise.class)
public abstract class SmearedPerlinNoiseMixin {
    @Shadow
    @Final
    private double fudgeYScale;

    /**
     * @author IJWFPS
     * @reason Eliminate per-volume scalar loops using hoisted Y/Z smeared Perlin tables.
     */
    @Overwrite
    public void addToVolume(
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude) {
        GradientNoiseAccessor gn = (GradientNoiseAccessor) (Object) this;
        SmearedPerlinFastPath.addToVolume(
                gn.ijwfps$perms(),
                gn.ijwfps$offsetX(),
                gn.ijwfps$offsetY(),
                gn.ijwfps$offsetZ(),
                this.fudgeYScale,
                buffer,
                volume,
                xzScale,
                yScale,
                amplitude);
    }
}
