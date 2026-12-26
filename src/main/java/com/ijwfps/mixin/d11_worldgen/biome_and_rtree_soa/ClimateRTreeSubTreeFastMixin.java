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
 * Packs all child bounding boxes of {@link Climate.RTree.SubTree} into a single contiguous
 * {@code long[13 * childCount]} SoA array (eliminating 8 pointer chases per child) with exact
 * monotonic early-exit once partial squared distance reaches {@code minDistance} (RFC-035).
 */
@Mixin(Climate.RTree.SubTree.class)
public abstract class ClimateRTreeSubTreeFastMixin<T> implements IjwfpsClimateNodeAccess<T> {
    @Shadow
    @Final
    private Climate.RTree.Node<T>[] children;

    @Unique
    private long[] ijwfps$childBounds;

    @Inject(method = "<init>(Ljava/util/List;Ljava/util/List;)V", at = @At("RETURN"))
    private void ijwfps$buildChildSoA(CallbackInfo ci) {
        Climate.RTree.Node<T>[] ch = this.children;
        int n = ch.length;
        long[] bounds = new long[n * 13];
        for (int i = 0; i < n; i++) {
            Climate.Parameter[] ps = ch[i].parameterSpace;
            int base = i * 13;
            bounds[base] = ps[0].min();
            bounds[base + 1] = ps[0].max();
            bounds[base + 2] = ps[1].min();
            bounds[base + 3] = ps[1].max();
            bounds[base + 4] = ps[2].min();
            bounds[base + 5] = ps[2].max();
            bounds[base + 6] = ps[3].min();
            bounds[base + 7] = ps[3].max();
            bounds[base + 8] = ps[4].min();
            bounds[base + 9] = ps[4].max();
            bounds[base + 10] = ps[5].min();
            bounds[base + 11] = ps[5].max();
            long off = ps[6].distance(0L);
            bounds[base + 12] = off * off;
        }
        this.ijwfps$childBounds = bounds;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object ijwfps$searchSoA(long t, long h, long c, long e, long d, long w, @Nullable Object candidate) {
        long minDistance = candidate == null
                ? Long.MAX_VALUE
                : ((IjwfpsClimateNodeAccess<T>) candidate).ijwfps$distance6(t, h, c, e, d, w);
        Object closestLeaf = candidate;
        Climate.RTree.Node<T>[] ch = this.children;
        long[] bounds = this.ijwfps$childBounds;

        for (int i = 0, base = 0, len = ch.length; i < len; i++, base += 13) {
            long dist = bounds[base + 12];
            if (dist >= minDistance) {
                continue;
            }
            long v;
            v = t - bounds[base + 1] + 1L;
            if (v <= 0L) {
                v = bounds[base] - t;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            v = h - bounds[base + 3] + 1L;
            if (v <= 0L) {
                v = bounds[base + 2] - h;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            v = c - bounds[base + 5] + 1L;
            if (v <= 0L) {
                v = bounds[base + 4] - c;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            v = e - bounds[base + 7] + 1L;
            if (v <= 0L) {
                v = bounds[base + 6] - e;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            v = d - bounds[base + 9] + 1L;
            if (v <= 0L) {
                v = bounds[base + 8] - d;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            v = w - bounds[base + 11] + 1L;
            if (v <= 0L) {
                v = bounds[base + 10] - w;
                if (v < 0L) v = 0L;
            }
            dist += v * v;
            if (dist >= minDistance) {
                continue;
            }

            Climate.RTree.Node<T> child = ch[i];
            Object leaf = ((IjwfpsClimateNodeAccess<T>) (Object) child).ijwfps$searchSoA(t, h, c, e, d, w, closestLeaf);
            long leafDistance =
                    child == leaf ? dist : ((IjwfpsClimateNodeAccess<T>) leaf).ijwfps$distance6(t, h, c, e, d, w);
            if (minDistance > leafDistance) {
                minDistance = leafDistance;
                closestLeaf = leaf;
            }
        }
        return closestLeaf;
    }
}
