package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.bridge.worldgen.IjwfpsLazyFiddleAccess;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Eliminates the eager 85 KiB {@code double[] fiddle} allocation and 10,584 LCG computations per
 * chunk in {@link CachedChunkBiomeResolver}, replacing them with:
 * <ul>
 *   <li>A uniform 8-corner {@code ==} fast path in {@code getBiome} (hits 85-90% with 0 fiddle math).
 *   <li>Cell-hoisted 8-corner stack fiddle computation in {@code fillWithQuery} (computes 8 corners
 *       once per 64-voxel non-uniform cell instead of 64x).
 *   <li>Stateless thread-safe on-demand fiddle evaluation on non-uniform {@code getBiome} queries.
 * </ul>
 * (RFC-035)
 */
@Mixin(CachedChunkBiomeResolver.class)
public abstract class CachedChunkBiomeResolverLazyMixin implements IjwfpsLazyFiddleAccess {
    @Shadow
    @Final
    private Holder<Biome>[] noiseBiomes;

    @Shadow
    @Final
    private int ySize;

    @Shadow
    @Final
    private int minQuartX;

    @Shadow
    @Final
    private int minQuartY;

    @Shadow
    @Final
    private int minQuartZ;

    @Unique
    private long ijwfps$seed;

    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 3))
    private int ijwfps$skipEagerFiddleArray(int axisCount) {
        return 0;
    }

    /**
     * @author IJWFPS
     * @reason Populate noiseBiomes without computing unused fiddle coordinates for uniform cells.
     */
    @Overwrite
    public void fill(NoiseBiomeResolver noiseBiomeResolver, long seed) {
        this.ijwfps$seed = seed;
        final int ys = this.ySize;
        final int mqx = this.minQuartX;
        final int mqy = this.minQuartY;
        final int mqz = this.minQuartZ;
        final Holder<Biome>[] biomes = this.noiseBiomes;
        int idx = 0;
        for (int x = 0; x < 6; x++) {
            int quartX = mqx + x;
            for (int z = 0; z < 6; z++) {
                int quartZ = mqz + z;
                for (int y = 0; y < ys; y++) {
                    biomes[idx++] = noiseBiomeResolver.getNoiseBiome(quartX, mqy + y, quartZ);
                }
            }
        }
    }

    @Override
    public Holder<Biome> ijwfps$getBiomeLazy(int x, int y, int z) {
        int sx = x - 2;
        int sy = y - 2;
        int sz = z - 2;
        int absQx = sx >> 2;
        int absQy = sy >> 2;
        int absQz = sz >> 2;
        int qx = absQx - this.minQuartX;
        int qy = absQy - this.minQuartY;
        int qz = absQz - this.minQuartZ;

        final int ys = this.ySize;
        final int ys6 = 6 * ys;
        final int idx0 = (qx * 6 + qz) * ys + qy;
        final int idx1 = idx0 + ys;
        final int idx2 = idx0 + 1;
        final int idx3 = idx1 + 1;
        final int idx4 = idx0 + ys6;
        final int idx5 = idx4 + ys;
        final int idx6 = idx4 + 1;
        final int idx7 = idx5 + 1;

        final Holder<Biome>[] biomes = this.noiseBiomes;
        final Holder<Biome> b0 = biomes[idx0];
        if (b0 == biomes[idx1]
                && b0 == biomes[idx2]
                && b0 == biomes[idx3]
                && b0 == biomes[idx4]
                && b0 == biomes[idx5]
                && b0 == biomes[idx6]
                && b0 == biomes[idx7]) {
            return b0;
        }

        double fx0 = (double) (sx & 3) * 0.25D;
        double fy0 = (double) (sy & 3) * 0.25D;
        double fz0 = (double) (sz & 3) * 0.25D;
        double fx1 = fx0 - 1.0D;
        double fy1 = fy0 - 1.0D;
        double fz1 = fz0 - 1.0D;

        final long seed = this.ijwfps$seed;
        int bestCorner = idx0;
        double bestDist = cornerDist(seed, absQx, absQy, absQz, fx0, fy0, fz0);

        double d = cornerDist(seed, absQx, absQy, absQz + 1, fx0, fy0, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx1;
        }
        d = cornerDist(seed, absQx, absQy + 1, absQz, fx0, fy1, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx2;
        }
        d = cornerDist(seed, absQx, absQy + 1, absQz + 1, fx0, fy1, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx3;
        }
        d = cornerDist(seed, absQx + 1, absQy, absQz, fx1, fy0, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx4;
        }
        d = cornerDist(seed, absQx + 1, absQy, absQz + 1, fx1, fy0, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx5;
        }
        d = cornerDist(seed, absQx + 1, absQy + 1, absQz, fx1, fy1, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx6;
        }
        d = cornerDist(seed, absQx + 1, absQy + 1, absQz + 1, fx1, fy1, fz1);
        if (bestDist > d) {
            bestCorner = idx7;
        }
        return biomes[bestCorner];
    }

    /**
     * @author IJWFPS
     * @reason Compute the 8 cell-corner fiddle offsets once per 4x4x4 non-uniform cell instead of per voxel.
     */
    @Overwrite
    private void fillWithQuery(
            PalettedContainer<Holder<Biome>> newBiomes,
            int offsetX,
            int offsetY,
            int offsetZ,
            int fromX,
            int fromY,
            int fromZ,
            int toX,
            int toZ,
            int toY) {
        // Every voxel in [fromX..toX] x [fromY..toY] x [fromZ..toZ] shares the exact same (absQx, absQy, absQz)
        int absQx = (offsetX + fromX - 2) >> 2;
        int absQy = (offsetY + fromY - 2) >> 2;
        int absQz = (offsetZ + fromZ - 2) >> 2;
        int qx = absQx - this.minQuartX;
        int qy = absQy - this.minQuartY;
        int qz = absQz - this.minQuartZ;

        final int ys = this.ySize;
        final int ys6 = 6 * ys;
        final int idx0 = (qx * 6 + qz) * ys + qy;
        final int idx1 = idx0 + ys;
        final int idx2 = idx0 + 1;
        final int idx3 = idx1 + 1;
        final int idx4 = idx0 + ys6;
        final int idx5 = idx4 + ys;
        final int idx6 = idx4 + 1;
        final int idx7 = idx5 + 1;

        final Holder<Biome>[] biomes = this.noiseBiomes;
        final Holder<Biome> b0 = biomes[idx0];
        final Holder<Biome> b1 = biomes[idx1];
        final Holder<Biome> b2 = biomes[idx2];
        final Holder<Biome> b3 = biomes[idx3];
        final Holder<Biome> b4 = biomes[idx4];
        final Holder<Biome> b5 = biomes[idx5];
        final Holder<Biome> b6 = biomes[idx6];
        final Holder<Biome> b7 = biomes[idx7];

        final long seed = this.ijwfps$seed;
        long s0 = BiomeManager.prepareFiddleSeed(seed, absQx, absQy, absQz);
        double c0x = BiomeManager.getFiddle(s0);
        s0 = BiomeManager.nextFiddleSeed(seed, s0);
        double c0y = BiomeManager.getFiddle(s0);
        double c0z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s0));

        long s1 = BiomeManager.prepareFiddleSeed(seed, absQx, absQy, absQz + 1);
        double c1x = BiomeManager.getFiddle(s1);
        s1 = BiomeManager.nextFiddleSeed(seed, s1);
        double c1y = BiomeManager.getFiddle(s1);
        double c1z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s1));

        long s2 = BiomeManager.prepareFiddleSeed(seed, absQx, absQy + 1, absQz);
        double c2x = BiomeManager.getFiddle(s2);
        s2 = BiomeManager.nextFiddleSeed(seed, s2);
        double c2y = BiomeManager.getFiddle(s2);
        double c2z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s2));

        long s3 = BiomeManager.prepareFiddleSeed(seed, absQx, absQy + 1, absQz + 1);
        double c3x = BiomeManager.getFiddle(s3);
        s3 = BiomeManager.nextFiddleSeed(seed, s3);
        double c3y = BiomeManager.getFiddle(s3);
        double c3z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s3));

        long s4 = BiomeManager.prepareFiddleSeed(seed, absQx + 1, absQy, absQz);
        double c4x = BiomeManager.getFiddle(s4);
        s4 = BiomeManager.nextFiddleSeed(seed, s4);
        double c4y = BiomeManager.getFiddle(s4);
        double c4z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s4));

        long s5 = BiomeManager.prepareFiddleSeed(seed, absQx + 1, absQy, absQz + 1);
        double c5x = BiomeManager.getFiddle(s5);
        s5 = BiomeManager.nextFiddleSeed(seed, s5);
        double c5y = BiomeManager.getFiddle(s5);
        double c5z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s5));

        long s6 = BiomeManager.prepareFiddleSeed(seed, absQx + 1, absQy + 1, absQz);
        double c6x = BiomeManager.getFiddle(s6);
        s6 = BiomeManager.nextFiddleSeed(seed, s6);
        double c6y = BiomeManager.getFiddle(s6);
        double c6z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s6));

        long s7 = BiomeManager.prepareFiddleSeed(seed, absQx + 1, absQy + 1, absQz + 1);
        double c7x = BiomeManager.getFiddle(s7);
        s7 = BiomeManager.nextFiddleSeed(seed, s7);
        double c7y = BiomeManager.getFiddle(s7);
        double c7z = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s7));

        for (int x = fromX; x <= toX; x++) {
            double fx0 = (double) ((offsetX + x - 2) & 3) * 0.25D;
            double fx1 = fx0 - 1.0D;
            double dx0 = Mth.square(fx0 + c0x);
            double dx1 = Mth.square(fx0 + c1x);
            double dx2 = Mth.square(fx0 + c2x);
            double dx3 = Mth.square(fx0 + c3x);
            double dx4 = Mth.square(fx1 + c4x);
            double dx5 = Mth.square(fx1 + c5x);
            double dx6 = Mth.square(fx1 + c6x);
            double dx7 = Mth.square(fx1 + c7x);
            for (int y = fromY; y <= toY; y++) {
                double fy0 = (double) ((offsetY + y - 2) & 3) * 0.25D;
                double fy1 = fy0 - 1.0D;
                double dxy0 = dx0 + Mth.square(fy0 + c0y);
                double dxy1 = dx1 + Mth.square(fy0 + c1y);
                double dxy2 = dx2 + Mth.square(fy1 + c2y);
                double dxy3 = dx3 + Mth.square(fy1 + c3y);
                double dxy4 = dx4 + Mth.square(fy0 + c4y);
                double dxy5 = dx5 + Mth.square(fy0 + c5y);
                double dxy6 = dx6 + Mth.square(fy1 + c6y);
                double dxy7 = dx7 + Mth.square(fy1 + c7y);
                for (int z = fromZ; z <= toZ; z++) {
                    double fz0 = (double) ((offsetZ + z - 2) & 3) * 0.25D;
                    double fz1 = fz0 - 1.0D;
                    Holder<Biome> best = b0;
                    double bestDist = dxy0 + Mth.square(fz0 + c0z);
                    double d;
                    d = dxy1 + Mth.square(fz1 + c1z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b1;
                    }
                    d = dxy2 + Mth.square(fz0 + c2z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b2;
                    }
                    d = dxy3 + Mth.square(fz1 + c3z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b3;
                    }
                    d = dxy4 + Mth.square(fz0 + c4z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b4;
                    }
                    d = dxy5 + Mth.square(fz1 + c5z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b5;
                    }
                    d = dxy6 + Mth.square(fz0 + c6z);
                    if (bestDist > d) {
                        bestDist = d;
                        best = b6;
                    }
                    d = dxy7 + Mth.square(fz1 + c7z);
                    if (bestDist > d) {
                        best = b7;
                    }
                    newBiomes.setUnchecked(x, y, z, best);
                }
            }
        }
    }

    @Unique
    private static double cornerDist(long seed, int qx, int qy, int qz, double dx, double dy, double dz) {
        long s = BiomeManager.prepareFiddleSeed(seed, qx, qy, qz);
        double fx = BiomeManager.getFiddle(s);
        s = BiomeManager.nextFiddleSeed(seed, s);
        double fy = BiomeManager.getFiddle(s);
        double fz = BiomeManager.getFiddle(BiomeManager.nextFiddleSeed(seed, s));
        return Mth.square(dx + fx) + Mth.square(dy + fy) + Mth.square(dz + fz);
    }
}
