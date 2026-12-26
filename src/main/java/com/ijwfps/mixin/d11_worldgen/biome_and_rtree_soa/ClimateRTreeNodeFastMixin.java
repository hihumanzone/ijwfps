package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.bridge.worldgen.IjwfpsClimateNodeAccess;
import net.minecraft.world.level.biome.Climate;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flattens {@code Climate$RTree$Node}'s 7-element {@code Climate.Parameter[]} into inline primitive
 * bounds plus precomputed squared offset distance ({@code target[6] == 0}) on each immutable node
 * (RFC-035).
 */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree$Node")
public abstract class ClimateRTreeNodeFastMixin<T> implements IjwfpsClimateNodeAccess<T> {
    @Shadow
    @Final
    protected Climate.Parameter[] parameterSpace;

    @Unique
    protected long ijwfps$min0, ijwfps$max0;
    @Unique
    protected long ijwfps$min1, ijwfps$max1;
    @Unique
    protected long ijwfps$min2, ijwfps$max2;
    @Unique
    protected long ijwfps$min3, ijwfps$max3;
    @Unique
    protected long ijwfps$min4, ijwfps$max4;
    @Unique
    protected long ijwfps$min5, ijwfps$max5;

    @Unique
    protected long ijwfps$offsetDistSq;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$flattenNodeBounds(CallbackInfo ci) {
        Climate.Parameter[] ps = this.parameterSpace;
        if (ps != null && ps.length >= 7) {
            this.ijwfps$min0 = ps[0].min();
            this.ijwfps$max0 = ps[0].max();
            this.ijwfps$min1 = ps[1].min();
            this.ijwfps$max1 = ps[1].max();
            this.ijwfps$min2 = ps[2].min();
            this.ijwfps$max2 = ps[2].max();
            this.ijwfps$min3 = ps[3].min();
            this.ijwfps$max3 = ps[3].max();
            this.ijwfps$min4 = ps[4].min();
            this.ijwfps$max4 = ps[4].max();
            this.ijwfps$min5 = ps[5].min();
            this.ijwfps$max5 = ps[5].max();
            long off = ps[6].distance(0L);
            this.ijwfps$offsetDistSq = off * off;
        }
    }

    @Override
    public long ijwfps$distance6(long t, long h, long c, long e, long d, long w) {
        long dist = this.ijwfps$offsetDistSq;
        long v;
        v = t - this.ijwfps$max0 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min0 - t;
            if (v < 0L) v = 0L;
        }
        dist += v * v;

        v = h - this.ijwfps$max1 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min1 - h;
            if (v < 0L) v = 0L;
        }
        dist += v * v;

        v = c - this.ijwfps$max2 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min2 - c;
            if (v < 0L) v = 0L;
        }
        dist += v * v;

        v = e - this.ijwfps$max3 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min3 - e;
            if (v < 0L) v = 0L;
        }
        dist += v * v;

        v = d - this.ijwfps$max4 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min4 - d;
            if (v < 0L) v = 0L;
        }
        dist += v * v;

        v = w - this.ijwfps$max5 + 1L;
        if (v <= 0L) {
            v = this.ijwfps$min5 - w;
            if (v < 0L) v = 0L;
        }
        dist += v * v;
        return dist;
    }

    @Override
    public Object ijwfps$searchSoA(long t, long h, long c, long e, long d, long w, @Nullable Object candidate) {
        return this;
    }
}
