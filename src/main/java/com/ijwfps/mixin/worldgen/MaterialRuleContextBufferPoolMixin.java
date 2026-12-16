package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.worldgen.IjwfpsDensityFloatPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses bounded per-worker-thread surface height buffers inside
 * {@link MaterialRuleContext#getMinSurfaceLevel()} when inside {@code NoiseBasedChunkGenerator#buildTerrain}
 * scope ({@code V3-F1}).
 */
@Mixin(MaterialRuleContext.class)
public abstract class MaterialRuleContextBufferPoolMixin {
    @Redirect(
            method = "getMinSurfaceLevel",
            at = @At(
                    value = "INVOKE",
                    target =
                            "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private DensityBuffer ijwfps$acquireScopedSurfaceBuffer(int size) {
        IjwfpsDensityFloatPool.prepareSurfaceFloatArray(size);
        try {
            return DensityBuffer.createUnpooled(size);
        } finally {
            IjwfpsDensityFloatPool.clearPending();
        }
    }
}
