package com.ijwfps.core.light;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LightChunk;

/**
 * 4-slot 2D modular cache for {@code LightEngine.getChunk(int, int)}.
 * Preserves caching of null misses using {@link ChunkPos#INVALID_CHUNK_POS}.
 */
public final class DirectChunkCache {
    private static final int SIZE = 4;

    private final long[] keys = new long[SIZE];
    private final LightChunk[] chunks = new LightChunk[SIZE];

    public DirectChunkCache() {
        clear();
    }

    public static int slot(int chunkX, int chunkZ) {
        return (chunkX & 1) | ((chunkZ & 1) << 1);
    }

    public boolean hit(long packedChunkPos, int slot) {
        return keys[slot] == packedChunkPos;
    }

    public LightChunk chunkAt(int slot) {
        return chunks[slot];
    }

    public void put(long packedChunkPos, int slot, LightChunk chunk) {
        keys[slot] = packedChunkPos;
        chunks[slot] = chunk;
    }

    public void clear() {
        for (int i = 0; i < SIZE; i++) {
            keys[i] = ChunkPos.INVALID_CHUNK_POS;
            chunks[i] = null;
        }
    }
}
