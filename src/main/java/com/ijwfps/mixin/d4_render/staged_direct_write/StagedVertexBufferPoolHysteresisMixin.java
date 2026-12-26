package com.ijwfps.mixin.d4_render.staged_direct_write;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.device.GpuDevice;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds 2-frame warm hysteresis (capped at 6 idle buffers) to
 * {@link StagedVertexBuffer.GpuBufferPool#endFrame(GpuDevice)} so warm Vulkan staging/vertex/index
 * buffers survive brief frame-count dips without {@code vmaCreateBuffer}/{@code vmaDestroyBuffer}
 * churn, while still closing all buffers deterministically on {@link #close()} (RFC-040).
 */
@Mixin(StagedVertexBuffer.GpuBufferPool.class)
public abstract class StagedVertexBufferPoolHysteresisMixin {
    @Unique
    private static final int IJWFPS_MAX_IDLE_BUFFERS = 6;

    @Shadow
    @Final
    private List<GpuBuffer> available;

    @Shadow
    @Final
    private List<GpuBuffer> usedThisFrame;

    @Shadow
    @Final
    private List<StagedVertexBuffer.GpuBufferPool.PendingRecycle> pendingRecycle;

    @Shadow
    protected abstract void tryRecycleBuffers();

    @Unique
    private List<GpuBuffer> ijwfps$staleOnce = new ArrayList<>(4);

    @Unique
    private List<GpuBuffer> ijwfps$staleScratch = new ArrayList<>(4);

    /**
     * @author IJWFPS
     * @reason Retain warm GpuBuffers across 1 quiet frame before destroying (zero alloc per frame, capped at 6).
     */
    @Overwrite
    public void endFrame(GpuDevice device) {
        if (!this.usedThisFrame.isEmpty()) {
            GpuFence fence = device.createCommandEncoder().createFence();
            this.pendingRecycle.add(
                    new StagedVertexBuffer.GpuBufferPool.PendingRecycle(List.copyOf(this.usedThisFrame), fence));
            this.usedThisFrame.clear();
        }

        List<GpuBuffer> avail = this.available;
        List<GpuBuffer> prevStale = this.ijwfps$staleOnce;
        List<GpuBuffer> nextStale = this.ijwfps$staleScratch;
        nextStale.clear();

        if (!avail.isEmpty()) {
            int kept = 0;
            for (int i = avail.size() - 1; i >= 0; i--) {
                GpuBuffer buf = avail.get(i);
                if (ijwfps$containsRef(prevStale, buf) || kept >= IJWFPS_MAX_IDLE_BUFFERS) {
                    avail.remove(i);
                    buf.close();
                } else {
                    nextStale.add(buf);
                    kept++;
                }
            }
        }
        prevStale.clear();
        this.ijwfps$staleOnce = nextStale;
        this.ijwfps$staleScratch = prevStale;

        this.tryRecycleBuffers();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$clearHysteresisRefsOnClose(CallbackInfo ci) {
        this.ijwfps$staleOnce.clear();
        this.ijwfps$staleScratch.clear();
    }

    @Unique
    private static boolean ijwfps$containsRef(List<GpuBuffer> list, GpuBuffer target) {
        for (int i = 0, n = list.size(); i < n; i++) {
            if (list.get(i) == target) {
                return true;
            }
        }
        return false;
    }
}
