package com.ijwfps.mixin.d9_server.chunk_cache_spatial;

import com.ijwfps.bridge.server.IjwfpsSpatialChunkCache;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Overrides {@link Level#getChunk(int, int, ChunkStatus, boolean)} on {@link ServerLevel} to
 * route main-thread {@link ChunkStatus#FULL} lookups directly through {@link ServerChunkCache}'s
 * zero-allocation 8x8 spatial cache (RFC-030).
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelSpatialChunkMixin extends Level {
    @Shadow
    @Final
    private ServerChunkCache chunkSource;

    protected ServerLevelSpatialChunkMixin(
            WritableLevelData levelData,
            ResourceKey<Level> dimension,
            RegistryAccess registryAccess,
            Holder<DimensionType> dimensionTypeRegistration,
            boolean isClientSide,
            int maxChainedNeighborUpdates) {
        super(levelData, dimension, registryAccess, dimensionTypeRegistration, isClientSide, maxChainedNeighborUpdates);
    }

    @Override
    public @Nullable ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) {
        ChunkAccess chunk = status == ChunkStatus.FULL
                ? ((IjwfpsSpatialChunkCache) this.chunkSource).ijwfps$getFullChunkFast(chunkX, chunkZ, load)
                : this.chunkSource.getChunk(chunkX, chunkZ, status, load);
        if (chunk == null && load) {
            throw new IllegalStateException("Should always be able to create a chunk!");
        }
        return chunk;
    }
}
