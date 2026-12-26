package com.ijwfps.bridge.server;

import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;

/**
 * Bridge on {@link net.minecraft.server.level.ServerChunkCache} exposing a zero-allocation
 * main-thread 8x8 spatial FULL-chunk cache lookup (RFC-030).
 */
public interface IjwfpsSpatialChunkCache {
    @Nullable
    ChunkAccess ijwfps$getFullChunkFast(int chunkX, int chunkZ, boolean load);
}
