package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.bridge.worldgen.IjwfpsClimateRTreeAccess;
import com.ijwfps.core.worldgen.IjwfpsDensityBufferPool;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates {@link Climate.TargetPoint} allocations (~150 MiB/trial), per-quart
 * {@code Either.map} parameter lookups, and unpooled chunk biome {@link DensityBuffer} allocations
 * inside {@link MultiNoiseBiomeSource#createResolverForChunk} (RFC-034, RFC-035).
 */
@Mixin(MultiNoiseBiomeSource.class)
public abstract class MultiNoiseBiomeSourceFastMixin {
    @Shadow
    protected abstract Climate.ParameterList<Holder<Biome>> parameters();

    /**
     * @author IJWFPS
     * @reason Hoist ParameterList, borrow scoped DensityBuffers, and query RTree directly with 6 primitive longs.
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    public NoiseBiomeResolver createResolverForChunk(
            Climate.Sampler sampler,
            int minQuartX,
            int minQuartY,
            int minQuartZ,
            int quartSizeX,
            int quartSizeY,
            int quartSizeZ) {
        DensityVolume volume = new DensityVolume(
                quartSizeX,
                quartSizeY,
                quartSizeZ,
                QuartPos.toBlock(minQuartX),
                QuartPos.toBlock(minQuartY),
                QuartPos.toBlock(minQuartZ),
                4,
                4,
                4);
        int size = volume.size();
        DensityBuffer temperature = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        DensityBuffer vegetation = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        DensityBuffer continents = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        DensityBuffer erosion = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        DensityBuffer depth = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        DensityBuffer ridges = IjwfpsDensityBufferPool.acquireInActiveScopeOrUnpooled(size);
        sampler.temperature().sampleVolume(temperature, volume);
        sampler.humidity().sampleVolume(vegetation, volume);
        sampler.continentalness().sampleVolume(continents, volume);
        sampler.erosion().sampleVolume(erosion, volume);
        sampler.depth().sampleVolume(depth, volume);
        sampler.weirdness().sampleVolume(ridges, volume);

        float[] tArr = temperature.asArrayUnsafe();
        float[] vArr = vegetation.asArrayUnsafe();
        float[] cArr = continents.asArrayUnsafe();
        float[] eArr = erosion.asArrayUnsafe();
        float[] dArr = depth.asArrayUnsafe();
        float[] rArr = ridges.asArrayUnsafe();
        Climate.ParameterList<Holder<Biome>> params = this.parameters();
        IjwfpsClimateRTreeAccess<Holder<Biome>> directSearch =
                (IjwfpsClimateRTreeAccess<Holder<Biome>>) (Object) params;

        return (quartX, quartY, quartZ) -> {
            int index = volume.indexUnchecked(quartX - minQuartX, quartY - minQuartY, quartZ - minQuartZ);
            return directSearch.ijwfps$searchDirect(
                    Climate.quantizeCoord(tArr[index]),
                    Climate.quantizeCoord(vArr[index]),
                    Climate.quantizeCoord(cArr[index]),
                    Climate.quantizeCoord(eArr[index]),
                    Climate.quantizeCoord(dArr[index]),
                    Climate.quantizeCoord(rArr[index]));
        };
    }
}
