package com.ijwfps.mixin.d11_worldgen.biome_resolver;

import com.ijwfps.bridge.worldgen.IjwfpsLazyFiddleAccess;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates {@code ObjectArraySet} heap allocations per section in {@code CachedChunkBiomeResolver}
 * and unrolls the 8-corner Voronoi zoom lookup using flat array stride offsets.
 */
@Mixin(CachedChunkBiomeResolver.class)
public abstract class CachedChunkBiomeResolverMixin {
    @Unique
    private static final ThreadLocal<ObjectArraySet<Holder<Biome>>> IJWFPS_BIOME_SET =
            ThreadLocal.withInitial(() -> new ObjectArraySet<>(8));

    @Shadow
    @Final
    private Holder<Biome>[] noiseBiomes;

    @Shadow
    @Final
    private double[] fiddle;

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

    /**
     * @author IJWFPS
     * @reason Eliminate per-section ObjectArraySet heap allocation via thread-local reuse and single-biome scan.
     */
    @Overwrite
    private int countPossibleBiomesInSection(int quartYOffset) {
        final int ys = this.ySize;
        final int yStart = quartYOffset - 1;
        final Holder<Biome>[] arr = this.noiseBiomes;
        final Holder<Biome> first = arr[yStart];
        boolean single = true;
        outer:
        for (int x = 0; x < 6; x++) {
            int xOff = x * 6 * ys;
            for (int z = 0; z < 6; z++) {
                int base = xOff + z * ys + yStart;
                for (int y = 0; y < 6; y++) {
                    if (arr[base + y] != first) {
                        single = false;
                        break outer;
                    }
                }
            }
        }
        if (single) {
            return 1;
        }
        ObjectArraySet<Holder<Biome>> set = IJWFPS_BIOME_SET.get();
        set.clear();
        for (int x = 0; x < 6; x++) {
            int xOff = x * 6 * ys;
            for (int z = 0; z < 6; z++) {
                int base = xOff + z * ys + yStart;
                for (int y = 0; y < 6; y++) {
                    set.add(arr[base + y]);
                }
            }
        }
        int count = set.size();
        set.clear();
        return count;
    }

    /**
     * @author IJWFPS
     * @reason Unroll 8-corner Voronoi lookup with flat stride offsets and zero CallbackInfoReturnable allocation.
     */
    @Overwrite
    public Holder<Biome> getBiome(int x, int y, int z) {
        if ((Object) this instanceof IjwfpsLazyFiddleAccess lazy) {
            return lazy.ijwfps$getBiomeLazy(x, y, z);
        }
        int sx = x - 2;
        int sy = y - 2;
        int sz = z - 2;
        int qx = (sx >> 2) - this.minQuartX;
        int qy = (sy >> 2) - this.minQuartY;
        int qz = (sz >> 2) - this.minQuartZ;

        double fx0 = (double) (sx & 3) / 4.0D;
        double fy0 = (double) (sy & 3) / 4.0D;
        double fz0 = (double) (sz & 3) / 4.0D;
        double fx1 = fx0 - 1.0D;
        double fy1 = fy0 - 1.0D;
        double fz1 = fz0 - 1.0D;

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

        final double[] f = this.fiddle;
        int bestCorner = idx0;
        double bestDist = fiddleDist(f, idx0, fx0, fy0, fz0);

        double d = fiddleDist(f, idx1, fx0, fy0, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx1;
        }

        d = fiddleDist(f, idx2, fx0, fy1, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx2;
        }

        d = fiddleDist(f, idx3, fx0, fy1, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx3;
        }

        d = fiddleDist(f, idx4, fx1, fy0, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx4;
        }

        d = fiddleDist(f, idx5, fx1, fy0, fz1);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx5;
        }

        d = fiddleDist(f, idx6, fx1, fy1, fz0);
        if (bestDist > d) {
            bestDist = d;
            bestCorner = idx6;
        }

        d = fiddleDist(f, idx7, fx1, fy1, fz1);
        if (bestDist > d) {
            bestCorner = idx7;
        }

        return this.noiseBiomes[bestCorner];
    }

    @Unique
    private static double fiddleDist(double[] f, int cornerIdx, double dx, double dy, double dz) {
        int fi = cornerIdx * 3;
        return Mth.square(dx + f[fi]) + Mth.square(dy + f[fi + 1]) + Mth.square(dz + f[fi + 2]);
    }
}
