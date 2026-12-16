package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.worldgen.IjwfpsDensityFloatPool;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses worker-thread-local {@code float[]} buffers across {@link DensityBufferPool} misses and
 * returns aged-out buffers back to {@link IjwfpsDensityFloatPool} ({@code V3-F1}).
 */
@Mixin(DensityBufferPool.class)
public abstract class DensityBufferPoolMixin {
    @Shadow
    @Final
    private int maxAge;

    @Shadow
    @Final
    private List<ScopedDensityBuffer> buffers;

    @Shadow
    private @Nullable ScopedDensityBuffer tryTakeBest(int minCapacity, int maxCapacity) {
        throw new AssertionError();
    }

    /**
     * @author IJWFPS
     * @reason Source fresh ScopedDensityBuffer arrays from worker-thread bounded float[] pool on miss ({@code V3-F1}).
     */
    @Overwrite
    public ScopedDensityBuffer acquire(int size) {
        int roundedMinSize = Mth.roundToward(size, 16);
        ScopedDensityBuffer buffer = this.tryTakeBest(roundedMinSize, roundedMinSize * 2);
        if (buffer != null) {
            buffer.restore(size);
            return buffer;
        }
        IjwfpsDensityFloatPool.prepareNextFloatArray(roundedMinSize);
        try {
            return new ScopedDensityBuffer((DensityBufferPool) (Object) this, roundedMinSize, size);
        } finally {
            IjwfpsDensityFloatPool.clearPending();
        }
    }

    /**
     * @author IJWFPS
     * @reason Return aged-out ScopedDensityBuffer arrays to bounded thread pool without Predicate capture.
     */
    @Overwrite
    public void garbageCollect() {
        for (int i = this.buffers.size() - 1; i >= 0; i--) {
            ScopedDensityBuffer buf = this.buffers.get(i);
            if (buf.incrementAge() > this.maxAge) {
                this.buffers.remove(i);
                IjwfpsDensityFloatPool.releaseFloatArray(((DensityBufferAccessor) (Object) buf).ijwfps$values());
            }
        }
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void ijwfps$releaseOnClear(CallbackInfo ci) {
        for (int i = 0; i < this.buffers.size(); i++) {
            IjwfpsDensityFloatPool.releaseFloatArray(((DensityBufferAccessor) (Object) this.buffers.get(i)).ijwfps$values());
        }
    }
}
