package com.ijwfps.mixin.d3_vulkan.direct_buffer_mapping;

import com.ijwfps.bridge.vulkan.BufferViewCacheHolder;
import com.ijwfps.bridge.vulkan.PersistentMappingHolder;
import com.ijwfps.bridge.vulkan.PersistentMappingTarget;
import com.ijwfps.core.vulkan.BufferViewCache;
import com.ijwfps.core.vulkan.PersistentUnmapRunnable;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferViewCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps host-visible {@code VulkanGpuBuffer$Direct} buffers persistently mapped in VMA until buffer
 * destruction and maintains a bounded persistent {@code VkBufferView} cache across draws and frames.
 */
@Mixin(VulkanGpuBuffer.Direct.class)
public abstract class VulkanGpuBufferDirectMixin extends VulkanGpuBuffer
        implements BufferViewCacheHolder, PersistentMappingHolder, PersistentMappingTarget {
    @Shadow
    @Final
    protected VulkanDevice device;

    @Shadow
    @Final
    private long vmaAllocation;

    @Shadow
    private int mappingRefCount;

    @Shadow
    private boolean closed;

    @Unique
    private volatile long ijwfps$persistentPtr;

    @Unique
    private byte ijwfps$hostCachedState; // 0 = unknown, 1 = yes, -1 = no

    @Unique
    private BufferViewCache ijwfps$bufferViewCache;

    protected VulkanGpuBufferDirectMixin(long vkBuffer, int usage, long size) {
        super(vkBuffer, usage, size);
    }

    @Override
    public long ijwfps$ensurePersistentAddress() {
        return this.ijwfps$ensurePersistentMapped();
    }

    @Override
    public boolean ijwfps$isHostCachedCoherent() {
        byte state = this.ijwfps$hostCachedState;
        if (state != 0) {
            return state > 0;
        }
        if (this.closed) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer pFlags = stack.mallocInt(1);
            Vma.vmaGetAllocationMemoryProperties(this.device.vma(), this.vmaAllocation, pFlags);
            int flags = pFlags.get(0);
            // HOST_VISIBLE (2) | HOST_COHERENT (4) | HOST_CACHED (8) == 14
            boolean ok = (flags & 14) == 14;
            this.ijwfps$hostCachedState = ok ? (byte) 1 : (byte) -1;
            return ok;
        } catch (Throwable t) {
            this.ijwfps$hostCachedState = -1;
            return false;
        }
    }

    @Override
    public synchronized void ijwfps$decrementMappingRefCount() {
        this.mappingRefCount--;
    }

    @Override
    public long ijwfps$getOrCreateBufferView(VkDevice vkDevice, long offset, long range, int vkFormat) {
        if (this.closed) {
            return 0L;
        }
        BufferViewCache cache = this.ijwfps$bufferViewCache;
        if (cache == null) {
            cache = new BufferViewCache();
            this.ijwfps$bufferViewCache = cache;
        }
        long existing = cache.find(offset, range, vkFormat);
        if (existing != 0L) {
            return existing;
        }
        if (cache.isFull()) {
            return 0L;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer pView = stack.callocLong(1);
            VkBufferViewCreateInfo info = VkBufferViewCreateInfo.calloc(stack)
                    .sType$Default()
                    .buffer(this.vkBuffer())
                    .offset(offset)
                    .range(range)
                    .format(vkFormat);
            int rc = VK12.vkCreateBufferView(vkDevice, info, null, pView);
            VulkanUtils.crashIfFailure(this.device, rc, "Couldn't create buffer view for texel buffer");
            long created = pView.get(0);
            cache.put(offset, range, vkFormat, created);
            return created;
        }
    }

    /**
     * @author IJWFPS
     * @reason Synchronized refcount check matching persistent map/unmap locks.
     */
    @Overwrite
    public void close() {
        synchronized (this) {
            if (!this.closed) {
                this.closed = true;
                if (this.mappingRefCount != 0) {
                    throw new IllegalStateException("Attempt to close a mapped buffer");
                }
                this.device.createCommandEncoder().queueForDestroy(this);
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Uses persistent VMA mapping with atomic closed+refcount check under one lock.
     */
    @Overwrite
    public GpuBufferSlice.MappedView map(long offset, long length, boolean read, boolean write) {
        if (!read && !write) {
            throw new IllegalArgumentException("At least read or write must be true");
        }
        if (read && (this.usage() & 1) == 0) {
            throw new IllegalStateException("Buffer is not readable");
        }
        if (write && (this.usage() & 2) == 0) {
            throw new IllegalStateException("Buffer is not writable");
        }
        if (offset < 0L || length < 0L) {
            throw new IllegalArgumentException("Offset or length must be positive integer values");
        }
        if (length > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Mapping buffer slice larger than 2GB is not supported");
        }
        if (offset + length > this.size()) {
            throw new IllegalArgumentException("Cannot map slice of size " + length + " at offset " + offset
                    + " from buffer of size " + this.size());
        }
        long basePtr;
        synchronized (this) {
            if (this.closed) {
                throw new IllegalStateException("Buffer already closed");
            }
            basePtr = this.ijwfps$ensurePersistentMappedLocked();
            this.mappingRefCount++;
        }
        ByteBuffer viewBuf = MemoryUtil.memByteBuffer(basePtr + offset, (int) length);
        return new GpuBufferSlice.MappedView(this.slice(offset, length), viewBuf, new PersistentUnmapRunnable(this));
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void ijwfps$releasePersistentState(CallbackInfo ci) {
        if (this.ijwfps$bufferViewCache != null) {
            VkDevice vkDev = this.device.vkDevice();
            this.ijwfps$bufferViewCache.destroyAll(view -> VK12.vkDestroyBufferView(vkDev, view, null));
            this.ijwfps$bufferViewCache = null;
        }
        synchronized (this) {
            if (this.ijwfps$persistentPtr != 0L) {
                Vma.vmaUnmapMemory(this.device.vma(), this.vmaAllocation);
                this.ijwfps$persistentPtr = 0L;
            }
        }
    }

    @Unique
    private long ijwfps$ensurePersistentMapped() {
        long ptr = this.ijwfps$persistentPtr;
        if (ptr != 0L) {
            return ptr;
        }
        synchronized (this) {
            if (this.closed) {
                return 0L;
            }
            return this.ijwfps$ensurePersistentMappedLocked();
        }
    }

    @Unique
    private long ijwfps$ensurePersistentMappedLocked() {
        long ptr = this.ijwfps$persistentPtr;
        if (ptr != 0L) {
            return ptr;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer pData = stack.callocPointer(1);
            int rc = Vma.vmaMapMemory(this.device.vma(), this.vmaAllocation, pData);
            VulkanUtils.crashIfFailure(this.device, rc, "Failed to map buffer");
            ptr = pData.get(0);
            this.ijwfps$persistentPtr = ptr;
            return ptr;
        }
    }
}
