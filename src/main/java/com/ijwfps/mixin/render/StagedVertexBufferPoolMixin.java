package com.ijwfps.mixin.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.device.GpuDevice;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Prevents {@code StagedVertexBuffer$GpuBufferPool} from immediately destroying all idle recycled
 * GPU buffers at the end of every frame ({@code Vma.vmaCreateBuffer} / {@code vkDestroyBuffer} thrash),
 * retaining a bounded working set across frames and retiring only stale idle buffers.
 */
@Mixin(StagedVertexBuffer.GpuBufferPool.class)
public abstract class StagedVertexBufferPoolMixin {
    @Unique
    private static final int MAX_RETAINED_IDLE_BUFFERS = 16;

    @Unique
    private static final int IDLE_RETIRE_FRAMES = 120;

    @Shadow
    @Final
    private List<GpuBuffer> available;

    @Shadow
    @Final
    private List<GpuBuffer> usedThisFrame;

    @Shadow
    @Final
    private List<StagedVertexBuffer.GpuBufferPool.PendingRecycle> pendingRecycle;

    @Unique
    private int ijwfps$idleFrames;

    /**
     * @author IJWFPS
     * @reason Replaces removeIf lambda with indexed iteration and tracks idle pool age.
     */
    @Overwrite
    private void tryRecycleBuffers() {
        List<StagedVertexBuffer.GpuBufferPool.PendingRecycle> pending = this.pendingRecycle;
        for (int i = pending.size() - 1; i >= 0; i--) {
            StagedVertexBuffer.GpuBufferPool.PendingRecycle entry = pending.get(i);
            List<GpuBuffer> recycled = entry.tryRecycle();
            if (recycled != null) {
                this.available.addAll(recycled);
                int last = pending.size() - 1;
                if (i != last) {
                    pending.set(i, pending.get(last));
                }
                pending.remove(last);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Retains idle buffers across frames up to a bounded working set instead of freeing all buffers every frame.
     */
    @Overwrite
    public void endFrame(GpuDevice device) {
        if (!this.usedThisFrame.isEmpty()) {
            GpuFence fence = device.createCommandEncoder().createFence();
            this.pendingRecycle.add(
                    new StagedVertexBuffer.GpuBufferPool.PendingRecycle(List.copyOf(this.usedThisFrame), fence));
            this.usedThisFrame.clear();
            this.ijwfps$idleFrames = 0;
        } else if (!this.available.isEmpty()) {
            this.ijwfps$idleFrames++;
        }

        int availCount = this.available.size();
        if (availCount > 0 && (this.ijwfps$idleFrames >= IDLE_RETIRE_FRAMES || availCount > MAX_RETAINED_IDLE_BUFFERS)) {
            if (this.ijwfps$idleFrames >= IDLE_RETIRE_FRAMES) {
                for (int i = 0; i < availCount; i++) {
                    this.available.get(i).close();
                }
                this.available.clear();
                this.ijwfps$idleFrames = 0;
            } else {
                while (this.available.size() > MAX_RETAINED_IDLE_BUFFERS) {
                    this.available.removeFirst().close();
                }
            }
        }

        this.tryRecycleBuffers();
    }
}
