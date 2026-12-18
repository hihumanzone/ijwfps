package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.BufferViewCacheHolder;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.FrameDescriptorCache;
import com.ijwfps.core.vulkan.VulkanEncoderAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSampler;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import it.unimi.dsi.fastutil.objects.ReferenceList;
import java.nio.LongBuffer;
import java.util.List;
import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferViewCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkViewport;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Deduplicates redundant Vulkan pipeline, descriptor set, vertex/index buffer, viewport, and
 * scissor bindings and replaces per-draw {@code MemoryStack.stackPush()} scopes with encoder-owned
 * off-heap {@link DescriptorScratch} and per-submit {@link FrameDescriptorCache}.
 *
 * <p>Uses inline fields for vertex slots 0–1 (zero per-pass array allocation), preserves
 * RenderPearl's exact {@code VK_IMAGE_LAYOUT_GENERAL} image layout on every sampler and input
 * attachment descriptor, leaves {@code pushConstants} untouched, and delegates safely to vanilla if
 * the encoder bridge is unavailable.
 */
@Mixin(VulkanRenderPass.class)
public abstract class VulkanRenderPassMixin {
    @Shadow
    @Final
    private VulkanDevice device;

    @Shadow
    @Final
    private VulkanCommandEncoder encoder;

    @Shadow
    @Final
    private RenderPass.RenderArea renderArea;

    @Shadow
    @Final
    private int outputWidth;

    @Shadow
    @Final
    private int outputHeight;

    @Shadow
    protected VulkanRenderPipeline pipeline;

    @Shadow
    private boolean anyDescriptorDirty;

    @Shadow
    @Final
    protected ReferenceList<Object> uniforms;

    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @Shadow
    private static void setScissor(
            MemoryStack stack, VkCommandBuffer commandBuffer, int x, int y, int width, int height) {}

    @Unique
    private long ijwfps$lastVkPipeline;

    @Unique
    private long ijwfps$lastBoundDescriptorSet;

    @Unique
    private long ijwfps$lastBoundDescriptorLayout;

    @Unique
    private long ijwfps$vb0;

    @Unique
    private long ijwfps$vo0;

    @Unique
    private long ijwfps$vb1;

    @Unique
    private long ijwfps$vo1;

    @Unique
    private long[] ijwfps$extraVertexBuffers;

    @Unique
    private long[] ijwfps$extraVertexOffsets;

    @Unique
    private long ijwfps$lastIndexBuffer;

    @Unique
    private int ijwfps$lastIndexType = -1;

    @Unique
    private boolean ijwfps$hasViewport;

    @Unique
    private int ijwfps$vpX;

    @Unique
    private int ijwfps$vpY;

    @Unique
    private int ijwfps$vpW;

    @Unique
    private int ijwfps$vpH;

    @Unique
    private boolean ijwfps$hasScissor;

    @Unique
    private int ijwfps$scX;

    @Unique
    private int ijwfps$scY;

    @Unique
    private int ijwfps$scW;

    @Unique
    private int ijwfps$scH;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$seedInitialScissorState(CallbackInfo ci) {
        if (this.renderArea != null) {
            this.ijwfps$hasScissor = true;
            this.ijwfps$scX = this.renderArea.x();
            this.ijwfps$scY = this.renderArea.y();
            this.ijwfps$scW = this.renderArea.width();
            this.ijwfps$scH = this.renderArea.height();
        }
    }

    /**
     * @author IJWFPS
     * @reason Deduplicates redundant VkPipeline bindings without CallbackInfo allocation.
     */
    @Overwrite
    public void setPipeline(BackendRenderPipeline backendPipeline) {
        if (!(backendPipeline instanceof VulkanRenderPipeline next)) {
            throw new IllegalArgumentException("Pipeline must be instance of VulkanRenderPipeline");
        }
        this.pipeline = next;
        this.uniforms.clear();
        int maxUniform = next.maxUniformBinding();
        this.uniforms.size(maxUniform + 1);
        this.anyDescriptorDirty = maxUniform >= 0;
        long nextVkPipeline = next.vkPipeline();
        if (nextVkPipeline != this.ijwfps$lastVkPipeline) {
            this.ijwfps$lastVkPipeline = nextVkPipeline;
            if (next.pipelineLayout() != this.ijwfps$lastBoundDescriptorLayout) {
                this.ijwfps$lastBoundDescriptorSet = 0L;
            }
            VK12.vkCmdBindPipeline(this.commandBuffer(), VK12.VK_PIPELINE_BIND_POINT_GRAPHICS, nextVkPipeline);
        }
    }

    /**
     * @author IJWFPS
     * @reason Avoids CallbackInfo and unnecessary descriptor dirtying when uniform value is unchanged.
     */
    @Overwrite
    public void setUniform(int binding, Object value) {
        Object prev = this.uniforms.set(binding, value);
        if (!this.anyDescriptorDirty && !Objects.equals(prev, value)) {
            this.anyDescriptorDirty = true;
        }
    }

    /**
     * @author IJWFPS
     * @reason Deduplicates viewport calls and eliminates MemoryStack/CallbackInfo allocation.
     */
    @Overwrite
    public void setViewport(int x, int y, int width, int height) {
        if (this.ijwfps$hasViewport
                && this.ijwfps$vpX == x
                && this.ijwfps$vpY == y
                && this.ijwfps$vpW == width
                && this.ijwfps$vpH == height) {
            return;
        }
        this.ijwfps$hasViewport = true;
        this.ijwfps$vpX = x;
        this.ijwfps$vpY = y;
        this.ijwfps$vpW = width;
        this.ijwfps$vpH = height;
        if (this.encoder instanceof VulkanEncoderAccess access) {
            VK12.vkCmdSetViewport(this.commandBuffer(), 0, access.ijwfps$scratch().viewport(x, y, width, height));
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkViewport.Buffer vp = VkViewport.calloc(1, stack)
                    .x(x).y(y).width(width).height(height).minDepth(0.0F).maxDepth(1.0F);
            VK12.vkCmdSetViewport(this.commandBuffer(), 0, vp);
        }
    }

    /**
     * @author IJWFPS
     * @reason Deduplicates scissor calls and eliminates MemoryStack/CallbackInfo allocation.
     */
    @Overwrite
    public void enableScissor(int x, int y, int width, int height) {
        if (this.ijwfps$hasScissor
                && this.ijwfps$scX == x
                && this.ijwfps$scY == y
                && this.ijwfps$scW == width
                && this.ijwfps$scH == height) {
            return;
        }
        this.ijwfps$hasScissor = true;
        this.ijwfps$scX = x;
        this.ijwfps$scY = y;
        this.ijwfps$scW = width;
        this.ijwfps$scH = height;
        if (this.encoder instanceof VulkanEncoderAccess access) {
            VK12.vkCmdSetScissor(this.commandBuffer(), 0, access.ijwfps$scratch().rect2d(x, y, width, height));
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            setScissor(stack, this.commandBuffer(), x, y, width, height);
        }
    }

    /**
     * @author IJWFPS
     * @reason Resets scissor bounds accurately across renderArea and output bounds with zero CallbackInfo allocation.
     */
    @Overwrite
    public void disableScissor() {
        int x;
        int y;
        int w;
        int h;
        if (this.renderArea != null) {
            x = this.renderArea.x();
            y = this.renderArea.y();
            w = this.renderArea.width();
            h = this.renderArea.height();
        } else {
            x = 0;
            y = 0;
            w = this.outputWidth;
            h = this.outputHeight;
        }
        this.enableScissor(x, y, w, h);
    }

    /**
     * @author IJWFPS
     * @reason Deduplicates vertex buffer binds with inline slots 0–1 (zero per-pass array allocation)
     *     and eliminates MemoryStack/CallbackInfo allocation.
     */
    @Overwrite
    public void setVertexBuffer(int slot, GpuBufferSlice slice) {
        if (slice == null) {
            return;
        }
        long vkBuffer = ((VulkanGpuBuffer) slice.buffer()).vkBuffer();
        long offset = slice.offset();
        if (slot == 0) {
            if (this.ijwfps$vb0 == vkBuffer && this.ijwfps$vo0 == offset) {
                return;
            }
            this.ijwfps$vb0 = vkBuffer;
            this.ijwfps$vo0 = offset;
        } else if (slot == 1) {
            if (this.ijwfps$vb1 == vkBuffer && this.ijwfps$vo1 == offset) {
                return;
            }
            this.ijwfps$vb1 = vkBuffer;
            this.ijwfps$vo1 = offset;
        } else if (slot >= 2) {
            int extra = slot - 2;
            long[] extraBufs = this.ijwfps$extraVertexBuffers;
            long[] extraOffs = this.ijwfps$extraVertexOffsets;
            if (extraBufs != null
                    && extra < extraBufs.length
                    && extraBufs[extra] == vkBuffer
                    && extraOffs[extra] == offset) {
                return;
            }
            if (extraBufs == null) {
                int len = Math.max(extra + 1, 4);
                extraBufs = new long[len];
                extraOffs = new long[len];
                this.ijwfps$extraVertexBuffers = extraBufs;
                this.ijwfps$extraVertexOffsets = extraOffs;
            } else if (extra >= extraBufs.length) {
                int nextLen = Math.max(extra + 1, extraBufs.length << 1);
                long[] nextBufs = new long[nextLen];
                long[] nextOffs = new long[nextLen];
                System.arraycopy(extraBufs, 0, nextBufs, 0, extraBufs.length);
                System.arraycopy(extraOffs, 0, nextOffs, 0, extraOffs.length);
                extraBufs = nextBufs;
                extraOffs = nextOffs;
                this.ijwfps$extraVertexBuffers = extraBufs;
                this.ijwfps$extraVertexOffsets = extraOffs;
            }
            extraBufs[extra] = vkBuffer;
            extraOffs[extra] = offset;
        }
        if (this.encoder instanceof VulkanEncoderAccess access) {
            DescriptorScratch scratch = access.ijwfps$scratch();
            VK12.vkCmdBindVertexBuffers(
                    this.commandBuffer(),
                    slot,
                    scratch.singleLongA(vkBuffer),
                    scratch.singleLongB(offset));
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VK12.vkCmdBindVertexBuffers(
                    this.commandBuffer(), slot, stack.longs(vkBuffer), stack.longs(offset));
        }
    }

    /**
     * @author IJWFPS
     * @reason Deduplicates index buffer binds without CallbackInfo allocation.
     */
    @Overwrite
    public void setIndexBuffer(GpuBuffer buffer, IndexType indexType) {
        int vkIndexType = switch (indexType) {
            case SHORT -> VK12.VK_INDEX_TYPE_UINT16;
            case INT -> VK12.VK_INDEX_TYPE_UINT32;
        };
        long vkBuffer = ((VulkanGpuBuffer) buffer).vkBuffer();
        if (this.ijwfps$lastIndexBuffer == vkBuffer && this.ijwfps$lastIndexType == vkIndexType) {
            return;
        }
        this.ijwfps$lastIndexBuffer = vkBuffer;
        this.ijwfps$lastIndexType = vkIndexType;
        VK12.vkCmdBindIndexBuffer(this.commandBuffer(), vkBuffer, 0L, vkIndexType);
    }

    @WrapMethod(method = "pushDescriptors")
    private void ijwfps$pushDescriptors(Operation<Void> original) {
        if (!this.anyDescriptorDirty) {
            return;
        }
        if (!(this.encoder instanceof VulkanEncoderAccess access)) {
            original.call();
            return;
        }
        VulkanRenderPipeline pipe = this.pipeline;
        List<CompiledRenderPipeline.CreateInfo.Uniform> uniformDefs = pipe.uniforms();
        int count = uniformDefs.size();
        DescriptorScratch scratch = access.ijwfps$scratch();
        FrameDescriptorCache descCache = access.ijwfps$descriptorCache();
        long[] keyScratch = scratch.ensureKeyScratch(count);

        for (int i = 0; i < count; i++) {
            CompiledRenderPipeline.CreateInfo.Uniform u = uniformDefs.get(i);
            int binding = u.binding();
            Object val = this.uniforms.get(binding);
            if (val == null) {
                throw new IllegalStateException(
                        "Uniform at binding " + binding + " of type " + u.type() + " was not set");
            }
            int base = i * 3;
            switch (u.type()) {
                case UNIFORM_BUFFER -> {
                    GpuBufferSlice slice = (GpuBufferSlice) val;
                    keyScratch[base] = ((VulkanGpuBuffer) slice.buffer()).vkBuffer();
                    keyScratch[base + 1] = slice.offset();
                    keyScratch[base + 2] = slice.length();
                }
                case COMBINED_IMAGE_SAMPLER -> {
                    TextureViewAndSampler tvs = (TextureViewAndSampler) val;
                    keyScratch[base] = ((VulkanGpuSampler) tvs.sampler()).vkSampler();
                    keyScratch[base + 1] = ((VulkanGpuTextureView) tvs.view()).vkImageView();
                    keyScratch[base + 2] = 0L;
                }
                case TEXEL_BUFFER -> {
                    GpuBufferSlice slice = (GpuBufferSlice) val;
                    int vkFmt = VulkanConst.toVk(u.gpuFormat());
                    keyScratch[base] = ((VulkanGpuBuffer) slice.buffer()).vkBuffer();
                    keyScratch[base + 1] = slice.offset();
                    keyScratch[base + 2] = slice.length() ^ (((long) vkFmt) << 40);
                }
                case INPUT_ATTACHMENT -> {
                    VulkanGpuTextureView view = (VulkanGpuTextureView) val;
                    keyScratch[base] = view.vkImageView();
                    keyScratch[base + 1] = 0L;
                    keyScratch[base + 2] = 0L;
                }
            }
        }

        long setLayout = pipe.descriptorSetLayout();
        long pipeLayout = pipe.pipelineLayout();
        int descHash = FrameDescriptorCache.computeDescriptorHash(setLayout, count, keyScratch);
        long descriptorSet = descCache.findDescriptorSet(setLayout, count, descHash, keyScratch);
        if (descriptorSet == 0L) {
            descriptorSet = access.ijwfps$allocateDescriptorSet(setLayout);
            if (count > 0) {
                VkDevice vkDev = this.device.vkDevice();
                VkWriteDescriptorSet.Buffer writes = scratch.prepareWriteSets(count);
                for (int i = 0; i < count; i++) {
                    CompiledRenderPipeline.CreateInfo.Uniform u = uniformDefs.get(i);
                    int binding = u.binding();
                    Object val = this.uniforms.get(binding);
                    VkWriteDescriptorSet write = writes.get(i);
                    write.sType$Default();
                    write.pNext(0L);
                    write.dstSet(descriptorSet);
                    write.dstBinding(binding);
                    write.dstArrayElement(0);
                    write.descriptorCount(1);
                    write.pImageInfo(null);
                    write.pBufferInfo(null);
                    write.pTexelBufferView(null);
                    int base = i * 3;
                    switch (u.type()) {
                        case UNIFORM_BUFFER -> {
                            write.descriptorType(VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER);
                            write.pBufferInfo(scratch.nextBufferInfo(
                                    keyScratch[base], keyScratch[base + 1], keyScratch[base + 2]));
                        }
                        case COMBINED_IMAGE_SAMPLER -> {
                            write.descriptorType(VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER);
                            write.pImageInfo(scratch.nextImageInfo(
                                    keyScratch[base],
                                    keyScratch[base + 1],
                                    VK12.VK_IMAGE_LAYOUT_GENERAL));
                        }
                        case TEXEL_BUFFER -> {
                            GpuBufferSlice slice = (GpuBufferSlice) val;
                            int vkFmt = VulkanConst.toVk(u.gpuFormat());
                            long bufferView = ijwfps$resolveTexelBufferView(
                                    vkDev,
                                    access,
                                    descCache,
                                    scratch,
                                    slice.buffer(),
                                    keyScratch[base],
                                    keyScratch[base + 1],
                                    slice.length(),
                                    vkFmt);
                            write.descriptorType(VK12.VK_DESCRIPTOR_TYPE_UNIFORM_TEXEL_BUFFER);
                            write.pTexelBufferView(scratch.nextTexelViewPtr(bufferView));
                        }
                        case INPUT_ATTACHMENT -> {
                            write.descriptorType(VK12.VK_DESCRIPTOR_TYPE_INPUT_ATTACHMENT);
                            write.pImageInfo(scratch.nextImageInfo(
                                    0L,
                                    keyScratch[base],
                                    VK12.VK_IMAGE_LAYOUT_GENERAL));
                        }
                    }
                }
                writes.position(0).limit(count);
                VK12.vkUpdateDescriptorSets(vkDev, writes, null);
            }
            descCache.insertDescriptorSet(setLayout, count, descHash, keyScratch, descriptorSet);
        }

        if (descriptorSet != this.ijwfps$lastBoundDescriptorSet
                || pipeLayout != this.ijwfps$lastBoundDescriptorLayout) {
            VK12.vkCmdBindDescriptorSets(
                    this.commandBuffer(),
                    VK12.VK_PIPELINE_BIND_POINT_GRAPHICS,
                    pipeLayout,
                    0,
                    scratch.singleLongA(descriptorSet),
                    null);
            this.ijwfps$lastBoundDescriptorSet = descriptorSet;
            this.ijwfps$lastBoundDescriptorLayout = pipeLayout;
        }
        this.anyDescriptorDirty = false;
    }

    @Unique
    private long ijwfps$resolveTexelBufferView(
            VkDevice vkDev,
            VulkanEncoderAccess access,
            FrameDescriptorCache descCache,
            DescriptorScratch scratch,
            GpuBuffer buffer,
            long vkBuffer,
            long offset,
            long range,
            int vkFmt) {
        if (buffer instanceof BufferViewCacheHolder holder) {
            long cached = holder.ijwfps$getOrCreateBufferView(vkDev, offset, range, vkFmt);
            if (cached != 0L) {
                return cached;
            }
        }
        long view = descCache.findTransientBufferView(vkBuffer, offset, range, vkFmt);
        if (view != 0L) {
            return view;
        }
        VkBufferViewCreateInfo info = scratch.bufferViewCreateInfo();
        info.pNext(0L);
        info.flags(0);
        info.buffer(vkBuffer);
        info.offset(offset);
        info.range(range);
        info.format(vkFmt);
        LongBuffer pView = scratch.singleLongA(0L);
        int rc = VK12.vkCreateBufferView(vkDev, info, null, pView);
        VulkanUtils.crashIfFailure(this.device, rc, "Couldn't create buffer view for texel buffer");
        long created = pView.get(0);
        if (!descCache.insertTransientBufferView(vkBuffer, offset, range, vkFmt, created)) {
            access.ijwfps$queueDestroyBufferView(created);
        }
        return created;
    }
}
