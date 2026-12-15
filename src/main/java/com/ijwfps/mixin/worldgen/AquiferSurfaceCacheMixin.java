package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.noise.AquiferSurfaceCache;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces {@link Long2IntMap#computeIfAbsent} + lambda allocation in
 * {@code Aquifer$NoiseBasedAquifer.surfaceLevel} with a direct-mapped primitive array cache,
 * eliminating {@code Integer} boxing and {@code CallbackInfoReturnable} allocations.
 */
@Mixin(Aquifer.NoiseBasedAquifer.class)
public abstract class AquiferSurfaceCacheMixin {
    @Shadow @Final private DensitySampler.Bound surfaceLevel;
    @Shadow @Final private Long2IntMap surfaceLevelCache;

    @Unique
    private final AquiferSurfaceCache ijwfps$cache = new AquiferSurfaceCache();

    /**
     * @author IJWFPS
     * @reason Primitive unboxed surfaceLevel cache without Integer boxing or CallbackInfo.
     */
    @Overwrite
    private int surfaceLevel(int blockX, int blockZ) {
        int qx = QuartPos.toBlock(QuartPos.fromBlock(blockX));
        int qz = QuartPos.toBlock(QuartPos.fromBlock(blockZ));
        long key = ChunkPos.pack(qx, qz);
        int slot = AquiferSurfaceCache.slot(key);
        if (this.ijwfps$cache.contains(key, slot)) {
            return this.ijwfps$cache.valueAt(slot);
        }
        int val;
        if (this.surfaceLevelCache.containsKey(key)) {
            val = this.surfaceLevelCache.get(key);
        } else {
            val = Mth.floor(this.surfaceLevel.sampleValue(qx, 0, qz));
            this.surfaceLevelCache.put(key, val);
        }
        this.ijwfps$cache.put(key, slot, val);
        return val;
    }
}
