package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.TransientUploadSorter;
import com.ijwfps.core.vulkan.VulkanEncoderAccess;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.backend.util.TransientBlockAllocator;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanTransientMemory;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import java.nio.ByteBuffer;
import java.util.List;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces {@code IntStream.range().boxed()} + comparator sorting in {@code VulkanTransientMemory.multiUpload}
 * with a primitive index sort and swaps {@code endSubmit()}'s blanket {@code ALL_COMMANDS} barrier +
 * {@code MemoryStack.stackPush()} for direct encoder scratch barrier emission.
 */
@Mixin(VulkanTransientMemory.class)
public abstract class VulkanTransientMemoryMixin {
    @Shadow
    @Final
    private VulkanCommandEncoder encoder;

    @Shadow
    @Final
    private boolean useDeviceMemoryForMappedGpuStaging;

    @Shadow
    @Final
    private TransientBlockAllocator<?> cpuBlockAllocator;

    @Shadow
    @Final
    private TransientBlockAllocator<?> stagingBlockAllocator;

    @Shadow
    @Final
    private TransientBlockAllocator<?> gpuBlockAllocator;

    @Shadow
    @Final
    private TransientBlockAllocator<?> gpuMappedBlockAllocator;

    @Shadow
    private long submitIndex;

    @Shadow
    private boolean anyCommandRecorded;

    @Shadow
    private VkCommandBuffer commandBuffer;

    /**
     * @author IJWFPS
     * @reason Eliminates boxed Integer sorting and IntStream overhead on batch transient uploads.
     */
    @Overwrite
    public List<GpuBufferSlice> multiUpload(
            List<ByteBuffer> buffers, long alignment, int usage, boolean useStaging) {
        int n = buffers.size();
        ReferenceArrayList<GpuBufferSlice> results = new ReferenceArrayList<>(n);
        results.size(n);
        if (n == 0) {
            return results;
        }
        TransientMemory self = (TransientMemory) (Object) this;
        TransientBlockAllocator allocator = useStaging ? this.stagingBlockAllocator : this.gpuMappedBlockAllocator;
        int[] order = TransientUploadSorter.sortIndicesByRemaining(buffers);
        int remainingCount = n;

        while (remainingCount > 0) {
            boolean allocatedAny = false;
            for (int i = remainingCount - 1; i >= 0; i--) {
                int origIdx = order[i];
                ByteBuffer src = buffers.get(origIdx);
                int srcRemaining = src.remaining();
                if (!allocator.canAllocateInCurrentBlock(srcRemaining, alignment)) {
                    continue;
                }
                int last = remainingCount - 1;
                if (i != last) {
                    order[i] = order[last];
                }
                remainingCount = last;
                try (GpuBufferSlice.MappedView mapped = useStaging
                        ? self.allocateStaging(srcRemaining, alignment, usage)
                        : self.allocateGpuMapped(srcRemaining, alignment, usage)) {
                    MemoryUtil.memCopy(src, mapped.data());
                    results.set(origIdx, mapped.slice());
                }
                allocatedAny = true;
                break;
            }
            if (!allocatedAny) {
                int origIdx = order[--remainingCount];
                ByteBuffer src = buffers.get(origIdx);
                try (GpuBufferSlice.MappedView mapped = useStaging
                        ? self.allocateStaging(src.remaining(), alignment, usage)
                        : self.allocateGpuMapped(src.remaining(), alignment, usage)) {
                    MemoryUtil.memCopy(src, mapped.data());
                    results.set(origIdx, mapped.slice());
                }
            }
        }
        return results;
    }

    /**
     * @author IJWFPS
     * @reason Eliminate MemoryStack.stackPush() and narrow ALL_COMMANDS dst stage at submit end.
     */
    @Overwrite
    public void endSubmit() {
        this.cpuBlockAllocator.rotate().run();
        this.encoder.queueForDestroy(this.stagingBlockAllocator.rotate()::run);
        if (this.useDeviceMemoryForMappedGpuStaging) {
            this.encoder.queueForDestroy(this.gpuBlockAllocator.rotate()::run);
        } else {
            this.gpuBlockAllocator.rotate().run();
        }
        this.gpuMappedBlockAllocator.rotate();
        if (this.anyCommandRecorded) {
            ((VulkanEncoderAccess) this.encoder).ijwfps$emitTransientBufferBarrier(this.commandBuffer);
        }
        VK12.vkEndCommandBuffer(this.commandBuffer);
        this.commandBuffer = null;
        this.submitIndex++;
    }
}
