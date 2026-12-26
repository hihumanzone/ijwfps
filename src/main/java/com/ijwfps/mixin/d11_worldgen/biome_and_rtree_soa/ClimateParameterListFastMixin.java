package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.bridge.worldgen.IjwfpsClimateRTreeAccess;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Routes default {@link Climate.ParameterList#findValueIndex(Climate.TargetPoint)} through the
 * zero-allocation flat-SoA {@link IjwfpsClimateRTreeAccess} search while preserving custom
 * {@link Climate.DistanceMetric} overloads identically (RFC-035).
 */
@Mixin(Climate.ParameterList.class)
public abstract class ClimateParameterListFastMixin<T> implements IjwfpsClimateRTreeAccess<T> {
    @Shadow
    @Final
    private Climate.RTree<T> index;

    @Override
    @SuppressWarnings("unchecked")
    public T ijwfps$searchDirect(long t, long h, long c, long e, long d, long w) {
        return ((IjwfpsClimateRTreeAccess<T>) (Object) this.index).ijwfps$searchDirect(t, h, c, e, d, w);
    }

    /**
     * @author IJWFPS
     * @reason Dispatch default climate lookups directly into flat SoA RTree search without TargetPoint array copy.
     */
    @Overwrite
    public T findValueIndex(Climate.TargetPoint target) {
        return this.ijwfps$searchDirect(
                target.temperature(),
                target.humidity(),
                target.continentalness(),
                target.erosion(),
                target.depth(),
                target.weirdness());
    }
}
