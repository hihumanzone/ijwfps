package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.DirectChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LightEngine;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces {@link LightEngine#getChunk}'s 2-slot shifting cache with a 4-slot 2D modular cache
 * without {@code CallbackInfoReturnable} allocations.
 */
@Mixin(LightEngine.class)
public abstract class LightEngineMixin {
    @Shadow @Final protected LightChunkGetter chunkSource;

    @Unique
    private final DirectChunkCache ijwfps$chunkCache = new DirectChunkCache();

    /**
     * @author IJWFPS
     * @reason 2D modular chunk cache with zero CallbackInfo allocation.
     */
    @Overwrite
    protected @Nullable LightChunk getChunk(int chunkX, int chunkZ) {
        long packedPos = ChunkPos.pack(chunkX, chunkZ);
        int slot = DirectChunkCache.slot(chunkX, chunkZ);
        if (this.ijwfps$chunkCache.hit(packedPos, slot)) {
            return this.ijwfps$chunkCache.chunkAt(slot);
        }
        LightChunk chunk = this.chunkSource.getChunkForLighting(chunkX, chunkZ);
        this.ijwfps$chunkCache.put(packedPos, slot, chunk);
        return chunk;
    }

    /**
     * @author IJWFPS
     * @reason Clears 2D modular chunk cache without CallbackInfo allocation.
     */
    @Overwrite
    private void clearChunkCache() {
        this.ijwfps$chunkCache.clear();
    }
}
