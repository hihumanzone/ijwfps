package com.ijwfps.mixin.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Unrolls the 8-corner Voronoi zoom in {@link BiomeManager#getBiome(int, int, int)}
 * and replaces {@link Math#floorMod(long, int)} with a bitwise mask for positive power-of-2 modulus.
 */
@Mixin(BiomeManager.class)
public abstract class BiomeManagerMixin {
    @Shadow @Final private NoiseBiomeResolver noiseBiomeSource;
    @Shadow @Final private long biomeZoomSeed;

    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true)
    private void ijwfps$getBiomeFast(int x, int y, int z, CallbackInfoReturnable<Holder<Biome>> cir) {
        int shiftedX = x - 2;
        int shiftedY = y - 2;
        int shiftedZ = z - 2;
        int qx = shiftedX >> 2;
        int qy = shiftedY >> 2;
        int qz = shiftedZ >> 2;
        double fx0 = (double) (shiftedX & 3) / 4.0;
        double fy0 = (double) (shiftedY & 3) / 4.0;
        double fz0 = (double) (shiftedZ & 3) / 4.0;
        double fx1 = fx0 - 1.0;
        double fy1 = fy0 - 1.0;
        double fz1 = fz0 - 1.0;

        final long seed = this.biomeZoomSeed;
        int bestIdx = 0;
        double bestDist = Double.POSITIVE_INFINITY;

        double d0 = ijwfps$fiddledDist(seed, qx, qy, qz, fx0, fy0, fz0);
        if (bestDist > d0) { bestIdx = 0; bestDist = d0; }

        double d1 = ijwfps$fiddledDist(seed, qx, qy, qz + 1, fx0, fy0, fz1);
        if (bestDist > d1) { bestIdx = 1; bestDist = d1; }

        double d2 = ijwfps$fiddledDist(seed, qx, qy + 1, qz, fx0, fy1, fz0);
        if (bestDist > d2) { bestIdx = 2; bestDist = d2; }

        double d3 = ijwfps$fiddledDist(seed, qx, qy + 1, qz + 1, fx0, fy1, fz1);
        if (bestDist > d3) { bestIdx = 3; bestDist = d3; }

        double d4 = ijwfps$fiddledDist(seed, qx + 1, qy, qz, fx1, fy0, fz0);
        if (bestDist > d4) { bestIdx = 4; bestDist = d4; }

        double d5 = ijwfps$fiddledDist(seed, qx + 1, qy, qz + 1, fx1, fy0, fz1);
        if (bestDist > d5) { bestIdx = 5; bestDist = d5; }

        double d6 = ijwfps$fiddledDist(seed, qx + 1, qy + 1, qz, fx1, fy1, fz0);
        if (bestDist > d6) { bestIdx = 6; bestDist = d6; }

        double d7 = ijwfps$fiddledDist(seed, qx + 1, qy + 1, qz + 1, fx1, fy1, fz1);
        if (bestDist > d7) { bestIdx = 7; }

        int outX = (bestIdx & 4) == 0 ? qx : qx + 1;
        int outY = (bestIdx & 2) == 0 ? qy : qy + 1;
        int outZ = (bestIdx & 1) == 0 ? qz : qz + 1;
        cir.setReturnValue(this.noiseBiomeSource.getNoiseBiome(outX, outY, outZ));
    }

    @Unique
    private static double ijwfps$fiddledDist(long seed, int bx, int by, int bz, double dx, double dy, double dz) {
        long s = LinearCongruentialGenerator.next(seed, bx);
        s = LinearCongruentialGenerator.next(s, by);
        s = LinearCongruentialGenerator.next(s, bz);
        s = LinearCongruentialGenerator.next(s, bx);
        s = LinearCongruentialGenerator.next(s, by);
        s = LinearCongruentialGenerator.next(s, bz);
        double fiddleX = ((double) ((s >> 24) & 1023L) / 1024.0 - 0.5) * 0.9;
        s = LinearCongruentialGenerator.next(s, seed);
        double fiddleY = ((double) ((s >> 24) & 1023L) / 1024.0 - 0.5) * 0.9;
        s = LinearCongruentialGenerator.next(s, seed);
        double fiddleZ = ((double) ((s >> 24) & 1023L) / 1024.0 - 0.5) * 0.9;
        return Mth.square(dz + fiddleZ) + Mth.square(dy + fiddleY) + Mth.square(dx + fiddleX);
    }
}
