package com.ijwfps.mixin.d9_server.chunk_cache_spatial;

import com.ijwfps.bridge.server.IjwfpsSpatialChunkCache;
import java.util.Arrays;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Holds a 64-entry (8x8 chunk = 128x128 block) direct-mapped spatial cache for main-thread
 * {@link ChunkStatus#FULL} lookups on {@link ServerChunkCache}, invoked directly from
 * {@link ServerLevelSpatialChunkMixin} with zero {@code CallbackInfoReturnable} or wrapper
 * allocations (RFC-030).
 *
 * <p>Does not inject into {@link ServerChunkCache#getChunk}, so ModernFix's dead-server guard and
 * Lithium's {@code @Overwrite} remain completely untouched on misses and off-thread accesses.
 * Cleared on every {@link ServerChunkCache#clearCache()} call so zero unloaded chunks are retained.
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheSpatialMixin implements IjwfpsSpatialChunkCache {
    @Shadow
    @Final
    private Thread mainThread;

    @Shadow
    public abstract @Nullable ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load);

    @Unique
    private long[] ijwfps$spatialKeys;

    @Unique
    private ChunkAccess[] ijwfps$spatialChunks;

    @Unique
    private boolean ijwfps$spatialDirty;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initSpatialCache(CallbackInfo ci) {
        long[] keys = new long[64];
        Arrays.fill(keys, ChunkPos.INVALID_CHUNK_POS);
        this.ijwfps$spatialKeys = keys;
        this.ijwfps$spatialChunks = new ChunkAccess[64];
        this.ijwfps$spatialDirty = false;
    }

    @Override
    public @Nullable ChunkAccess ijwfps$getFullChunkFast(int x, int z, boolean load) {
        long[] keys = this.ijwfps$spatialKeys;
        if (keys != null && Thread.currentThread() == this.mainThread) {
            int slot = ((x & 7) << 3) | (z & 7);
            long packed = ChunkPos.pack(x, z);
            if (keys[slot] == packed) {
                ChunkAccess cached = this.ijwfps$spatialChunks[slot];
                if (cached != null) {
                    return cached;
                }
            }
            ChunkAccess chunk = this.getChunk(x, z, ChunkStatus.FULL, load);
            if (chunk != null && !(chunk instanceof EmptyLevelChunk)) {
                keys[slot] = packed;
                this.ijwfps$spatialChunks[slot] = chunk;
                this.ijwfps$spatialDirty = true;
            }
            return chunk;
        }
        return this.getChunk(x, z, ChunkStatus.FULL, load);
    }

    @Inject(method = "clearCache", at = @At("HEAD"))
    private void ijwfps$clearSpatialCache(CallbackInfo ci) {
        if (this.ijwfps$spatialDirty && this.ijwfps$spatialKeys != null) {
            Arrays.fill(this.ijwfps$spatialKeys, ChunkPos.INVALID_CHUNK_POS);
            Arrays.fill(this.ijwfps$spatialChunks, null);
            this.ijwfps$spatialDirty = false;
        }
    }
}
