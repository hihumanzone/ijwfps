package com.ijwfps.core.vulkan;

import java.nio.LongBuffer;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkBufferViewCreateInfo;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;
import org.lwjgl.vulkan.VkWriteDescriptorSet;

/**
 * Reusable native off-heap scratch structs owned per {@code VulkanCommandEncoder} and freed after
 * {@code VulkanQueue.waitIdle()} on encoder destruction, eliminating per-draw
 * {@code MemoryStack.stackPush()} and {@code calloc()} calls on hot Vulkan command recording paths.
 */
public final class DescriptorScratch {
    private static final int INITIAL_UNIFORM_CAPACITY = 16;

    private int uniformCapacity;
    private VkWriteDescriptorSet.Buffer writeSets;
    private VkDescriptorBufferInfo.Buffer bufferInfos;
    private VkDescriptorImageInfo.Buffer imageInfos;
    private LongBuffer texelViewPtrs;

    private VkDescriptorBufferInfo.Buffer[] bufferInfoSlots;
    private VkDescriptorImageInfo.Buffer[] imageInfoSlots;
    private LongBuffer[] texelViewSlots;
    private long[] keyScratch;

    private int nextBufferSlot;
    private int nextImageSlot;
    private int nextTexelSlot;

    private final LongBuffer singleLongA;
    private final LongBuffer singleLongB;
    private final VkBufferViewCreateInfo bufferViewCreateInfo;
    private final VkViewport.Buffer viewport;
    private final VkRect2D.Buffer rect2d;
    private final VkMemoryBarrier2.Buffer memoryBarrier;
    private final VkDependencyInfo dependencyInfo;
    private final VkBufferCopy.Buffer singleBufferCopy;

    public DescriptorScratch() {
        allocateUniformBuffers(INITIAL_UNIFORM_CAPACITY);

        this.singleLongA = MemoryUtil.memCallocLong(1);
        this.singleLongB = MemoryUtil.memCallocLong(1);
        this.bufferViewCreateInfo = VkBufferViewCreateInfo.calloc().sType$Default();
        this.viewport = VkViewport.calloc(1);
        this.rect2d = VkRect2D.calloc(1);
        this.memoryBarrier = VkMemoryBarrier2.calloc(1);
        this.memoryBarrier.sType$Default();
        this.dependencyInfo = VkDependencyInfo.calloc().sType$Default().pMemoryBarriers(this.memoryBarrier);
        this.singleBufferCopy = VkBufferCopy.calloc(1);
    }

    private void allocateUniformBuffers(int capacity) {
        this.uniformCapacity = capacity;
        this.writeSets = VkWriteDescriptorSet.calloc(capacity);
        this.bufferInfos = VkDescriptorBufferInfo.calloc(capacity);
        this.imageInfos = VkDescriptorImageInfo.calloc(capacity);
        this.texelViewPtrs = MemoryUtil.memCallocLong(capacity);
        this.bufferInfoSlots = new VkDescriptorBufferInfo.Buffer[capacity];
        this.imageInfoSlots = new VkDescriptorImageInfo.Buffer[capacity];
        this.texelViewSlots = new LongBuffer[capacity];
        long baseTexelAddr = MemoryUtil.memAddress(this.texelViewPtrs);
        for (int i = 0; i < capacity; i++) {
            this.bufferInfoSlots[i] = VkDescriptorBufferInfo.create(this.bufferInfos.address(i), 1);
            this.imageInfoSlots[i] = VkDescriptorImageInfo.create(this.imageInfos.address(i), 1);
            this.texelViewSlots[i] = MemoryUtil.memLongBuffer(baseTexelAddr + ((long) i << 3), 1);
        }
        this.keyScratch = new long[capacity * 3];
    }

    public void ensureUniformCapacity(int count) {
        if (count <= this.uniformCapacity) {
            return;
        }
        int newCap = Math.max(count, this.uniformCapacity << 1);
        this.writeSets.free();
        this.bufferInfos.free();
        this.imageInfos.free();
        MemoryUtil.memFree(this.texelViewPtrs);
        allocateUniformBuffers(newCap);
    }

    public long[] ensureKeyScratch(int uniformCount) {
        ensureUniformCapacity(uniformCount);
        return this.keyScratch;
    }

    public VkWriteDescriptorSet.Buffer prepareWriteSets(int count) {
        ensureUniformCapacity(count);
        this.writeSets.clear();
        this.writeSets.limit(count);
        this.nextBufferSlot = 0;
        this.nextImageSlot = 0;
        this.nextTexelSlot = 0;
        return this.writeSets;
    }

    public VkDescriptorBufferInfo.Buffer nextBufferInfo(long vkBuffer, long offset, long range) {
        VkDescriptorBufferInfo.Buffer slot = this.bufferInfoSlots[this.nextBufferSlot++];
        slot.position(0).limit(1);
        slot.buffer(vkBuffer);
        slot.offset(offset);
        slot.range(range);
        return slot;
    }

    public VkDescriptorImageInfo.Buffer nextImageInfo(long vkSampler, long vkImageView, int imageLayout) {
        VkDescriptorImageInfo.Buffer slot = this.imageInfoSlots[this.nextImageSlot++];
        slot.position(0).limit(1);
        slot.sampler(vkSampler);
        slot.imageView(vkImageView);
        slot.imageLayout(imageLayout);
        return slot;
    }

    public LongBuffer nextTexelViewPtr(long vkBufferView) {
        LongBuffer slot = this.texelViewSlots[this.nextTexelSlot++];
        slot.put(0, vkBufferView);
        slot.position(0).limit(1);
        return slot;
    }

    public LongBuffer singleLongA(long value) {
        this.singleLongA.put(0, value);
        this.singleLongA.position(0).limit(1);
        return this.singleLongA;
    }

    public LongBuffer singleLongB(long value) {
        this.singleLongB.put(0, value);
        this.singleLongB.position(0).limit(1);
        return this.singleLongB;
    }

    public VkBufferViewCreateInfo bufferViewCreateInfo() {
        return this.bufferViewCreateInfo;
    }

    public VkViewport.Buffer viewport(int x, int y, int width, int height) {
        this.viewport.position(0).limit(1);
        this.viewport.x(x).y(y).width(width).height(height).minDepth(0.0F).maxDepth(1.0F);
        return this.viewport;
    }

    public VkRect2D.Buffer rect2d(int x, int y, int width, int height) {
        this.rect2d.position(0).limit(1);
        this.rect2d.offset().set(x, y);
        this.rect2d.extent().set(width, height);
        return this.rect2d;
    }

    public VkBufferCopy.Buffer bufferCopy(long srcOffset, long dstOffset, long size) {
        this.singleBufferCopy.position(0).limit(1);
        this.singleBufferCopy.srcOffset(srcOffset).dstOffset(dstOffset).size(size);
        return this.singleBufferCopy;
    }

    public VkDependencyInfo barrierDependency(long srcStage, long srcAccess, long dstStage, long dstAccess) {
        this.memoryBarrier.position(0).limit(1);
        this.memoryBarrier
                .srcStageMask(srcStage)
                .srcAccessMask(srcAccess)
                .dstStageMask(dstStage)
                .dstAccessMask(dstAccess);
        return this.dependencyInfo;
    }

    public void free() {
        this.writeSets.free();
        this.bufferInfos.free();
        this.imageInfos.free();
        MemoryUtil.memFree(this.texelViewPtrs);
        MemoryUtil.memFree(this.singleLongA);
        MemoryUtil.memFree(this.singleLongB);
        this.bufferViewCreateInfo.free();
        this.viewport.free();
        this.rect2d.free();
        this.memoryBarrier.free();
        this.dependencyInfo.free();
        this.singleBufferCopy.free();
    }
}
