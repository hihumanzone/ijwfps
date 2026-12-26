package com.ijwfps.mixin.d11_worldgen.biome_and_rtree_soa;

import com.ijwfps.core.worldgen.IjwfpsDensityBufferPool;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Opens a strictly bounded worker-thread {@link IjwfpsDensityBufferPool} scope around
 * {@link ChunkGenerator#doCreateNoiseBiomes} so {@link MultiNoiseBiomeSourceFastMixin} can safely
 * recycle the 6 chunk-biome {@code DensityBuffer}s with zero aliasing or leaks (RFC-034, RFC-035).
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorBiomePoolMixin {
    @WrapMethod(method = "doCreateNoiseBiomes")
    private void ijwfps$scopeChunkBiomeDensityBuffers(
            Blender blender,
            RandomState randomState,
            ProtoChunk protoChunk,
            PalettedContainerFactory containerFactory,
            Operation<Void> original) {
        IjwfpsDensityBufferPool.ScopeToken token = IjwfpsDensityBufferPool.enterScope();
        try {
            original.call(blender, randomState, protoChunk, containerFactory);
        } finally {
            IjwfpsDensityBufferPool.exitScope(token);
        }
    }
}
