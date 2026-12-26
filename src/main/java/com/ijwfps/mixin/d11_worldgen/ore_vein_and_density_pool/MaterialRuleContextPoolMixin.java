package com.ijwfps.mixin.d11_worldgen.ore_vein_and_density_pool;

import com.ijwfps.bridge.worldgen.IjwfpsMaterialRuleContextAccess;
import com.ijwfps.core.worldgen.IjwfpsDensityBufferPool;
import java.util.ArrayList;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks and pools worker-thread {@link DensityBuffer} instances allocated by
 * {@link MaterialRuleContext} (preliminary surface and prefilled density getters) for explicit
 * release when {@code ChunkTerrainBuilder.fillChunk} finishes (RFC-034).
 */
@Mixin(MaterialRuleContext.class)
public abstract class MaterialRuleContextPoolMixin implements IjwfpsMaterialRuleContextAccess {
    @Unique
    private ArrayList<DensityBuffer> ijwfps$pooledBuffers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initPooledBuffers(CallbackInfo ci) {
        this.ijwfps$pooledBuffers = new ArrayList<>(4);
    }

    @Override
    public DensityBuffer ijwfps$acquirePooledBuffer(int size) {
        ArrayList<DensityBuffer> list = this.ijwfps$pooledBuffers;
        if (list == null) {
            return DensityBuffer.createUnpooled(size);
        }
        return IjwfpsDensityBufferPool.acquire(size, list);
    }

    @Override
    public void ijwfps$releasePooledBuffers() {
        if (this.ijwfps$pooledBuffers != null) {
            IjwfpsDensityBufferPool.releaseAll(this.ijwfps$pooledBuffers);
        }
    }

    @Redirect(
            method = "getMinSurfaceLevel",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private DensityBuffer ijwfps$poolPreliminarySurfaceBuffer(int size) {
        return this.ijwfps$acquirePooledBuffer(size);
    }
}
