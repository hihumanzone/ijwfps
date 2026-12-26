package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.bridge.worldgen.IjwfpsClimateNodeAccess;
import com.ijwfps.bridge.worldgen.IjwfpsClimateRTreeAccess;
import net.minecraft.world.level.biome.Climate;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes direct 6-long primitive SoA lookup on {@link Climate.RTree} bypassing
 * {@link Climate.TargetPoint}, {@code long[7]} scratch, and {@link Climate.DistanceMetric}
 * indirection for default distance queries (RFC-035).
 */
@Mixin(Climate.RTree.class)
public abstract class ClimateRTreeDirectSearchMixin<T> implements IjwfpsClimateRTreeAccess<T> {
    @Shadow
    @Final
    private Climate.RTree.Node<T> root;

    @Shadow
    @Final
    private ThreadLocal<Climate.RTree.@Nullable Leaf<T>> lastResult;

    @Override
    @SuppressWarnings("unchecked")
    public T ijwfps$searchDirect(long t, long h, long c, long e, long d, long w) {
        Climate.RTree.Leaf<T> prev = this.lastResult.get();
        Climate.RTree.Leaf<T> leaf = (Climate.RTree.Leaf<T>)
                ((IjwfpsClimateNodeAccess<T>) (Object) this.root).ijwfps$searchSoA(t, h, c, e, d, w, prev);
        this.lastResult.set(leaf);
        return leaf.value;
    }
}
