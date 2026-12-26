package com.ijwfps.mixin.d11_worldgen.ore_vein_and_density_pool;

import com.ijwfps.bridge.worldgen.IjwfpsMaterialRuleContextAccess;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Releases all pooled {@code DensityBuffer}s held by {@link MaterialRuleContext} when
 * {@link ChunkTerrainBuilder#fillChunk} exits (including exceptional exits via the method's
 * {@code finally} section release path) (RFC-034).
 */
@Mixin(ChunkTerrainBuilder.class)
public abstract class ChunkTerrainBuilderPoolReleaseMixin {
    @Shadow
    @Final
    private MaterialRuleContext ruleContext;

    @Inject(method = "fillChunk", at = @At("RETURN"))
    private void ijwfps$releaseDensityBuffersOnReturn(
            ChunkAccess chunk, NoiseChunk noiseChunk, @Nullable CarvingMask carvingMask, CallbackInfo ci) {
        if ((Object) this.ruleContext instanceof IjwfpsMaterialRuleContextAccess access) {
            access.ijwfps$releasePooledBuffers();
        }
    }
}
