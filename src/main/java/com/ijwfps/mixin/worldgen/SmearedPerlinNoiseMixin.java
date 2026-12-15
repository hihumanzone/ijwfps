package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.noise.SmearedPerlinFastPath;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the nested scalar {@code SmearedPerlinNoise#addToVolume} loop with a pre-tabulated Y-column
 * fast path and unpacked permutation/gradient tables published safely via {@code volatile}.
 */
@Mixin(SmearedPerlinNoise.class)
public abstract class SmearedPerlinNoiseMixin {
    @Shadow
    @Final
    private double fudgeYScale;

    @Unique
    private volatile int[] ijwfps$unpackedPerms;

    @Inject(method = "addToVolume", at = @At("HEAD"), cancellable = true)
    private void ijwfps$addToVolumeFast(
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude,
            CallbackInfo ci) {
        float[] raw = buffer.asArrayUnsafe();
        if (raw == null) {
            return;
        }
        int[] perms = this.ijwfps$unpackedPerms;
        GradientNoiseAccessor gn = (GradientNoiseAccessor) (Object) this;
        if (perms == null) {
            perms = SmearedPerlinFastPath.unpackPerms(gn.ijwfps$perms());
            this.ijwfps$unpackedPerms = perms;
        }
        SmearedPerlinFastPath.addToVolume(
                raw,
                volume.sizeX(),
                volume.sizeY(),
                volume.sizeZ(),
                volume.minBlockX(),
                volume.minBlockY(),
                volume.minBlockZ(),
                volume.stepBlockX(),
                volume.stepBlockY(),
                volume.stepBlockZ(),
                perms,
                gn.ijwfps$offsetX(),
                gn.ijwfps$offsetY(),
                gn.ijwfps$offsetZ(),
                this.fudgeYScale,
                xzScale,
                yScale,
                amplitude);
        ci.cancel();
    }
}
