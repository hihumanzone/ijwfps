package com.ijwfps.mixin.render;

import com.ijwfps.core.render.IjwfpsBufferResultAccess;
import com.ijwfps.core.vulkan.FrontendEncoderAccess;
import com.ijwfps.core.vulkan.PersistentMappingHolder;
import com.ijwfps.core.vulkan.VulkanEncoderAccess;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import java.nio.ByteBuffer;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates transient {@code MappedView}, {@code PersistentUnmapRunnable}, {@code GpuBufferSlice},
 * and {@code ByteBuffer} wrappers in {@link StagedVertexBuffer#uploadDrawsToBuffers}, and coalesces
 * adjacent vertex/index buffer copies behind one scoped post-transfer barrier.
 */
@Mixin(net.minecraft.client.renderer.StagedVertexBuffer.class)
public abstract class StagedVertexBufferUploadMixin {
    @Shadow
    @Final
    private net.minecraft.client.renderer.StagedVertexBuffer.GpuBufferPool stagingGpuBufferPool;

    @Shadow
    private static CompactVectorArray decodeSortingPoints(net.minecraft.client.renderer.StagedVertexBuffer.Draw draw) {
        return null;
    }

    /**
     * @author IJWFPS
     * @reason Direct persistent staging memCopy and coalesced dual buffer-copy barrier.
     */
    @Overwrite
    private void uploadDrawsToBuffers(
            GpuDevice device,
            List<net.minecraft.client.renderer.StagedVertexBuffer.Draw> draws,
            GpuBuffer vertexGpuBuffer,
            @Nullable GpuBuffer indexGpuBuffer,
            int vertexBufferSize,
            int indexBufferSize) {
        CommandEncoder commandEncoder = device.createCommandEncoder();
        int stagingBufferSize = vertexBufferSize + indexBufferSize;
        GpuBuffer stagingBuffer = this.stagingGpuBufferPool.acquire(device, stagingBufferSize);

        if (stagingBuffer instanceof PersistentMappingHolder holder && !stagingBuffer.isClosed()) {
            long baseAddr = holder.ijwfps$ensurePersistentAddress();
            if (baseAddr != 0L) {
                boolean hasSortedDraws = false;
                int drawCount = draws.size();
                for (int i = 0; i < drawCount; i++) {
                    net.minecraft.client.renderer.StagedVertexBuffer.Draw draw = draws.get(i);
                    if (draw.isEmpty()) {
                        continue;
                    }
                    long dst = baseAddr + draw.vertexOffset;
                    List<ByteBufferBuilder.Result> slices = draw.vertexBufferSlices;
                    for (int s = 0, sn = slices.size(); s < sn; s++) {
                        ByteBufferBuilder.Result slice = slices.get(s);
                        if (slice instanceof IjwfpsBufferResultAccess access) {
                            int len = access.ijwfps$size();
                            MemoryUtil.memCopy(access.ijwfps$address(), dst, len);
                            dst += len;
                        } else {
                            ByteBuffer bb = slice.byteBuffer();
                            int len = bb.remaining();
                            MemoryUtil.memCopy(MemoryUtil.memAddress(bb), dst, len);
                            dst += len;
                        }
                    }
                    if (indexGpuBuffer != null && draw.quadSorting != null) {
                        hasSortedDraws = true;
                    } else {
                        draw.freeVertexData();
                    }
                }
                if (hasSortedDraws) {
                    ByteBuffer indexView = MemoryUtil.memByteBuffer(baseAddr + vertexBufferSize, indexBufferSize);
                    for (int i = 0; i < drawCount; i++) {
                        net.minecraft.client.renderer.StagedVertexBuffer.Draw draw = draws.get(i);
                        if (!draw.isEmpty() && draw.quadSorting != null) {
                            MeshData.SortState sortState =
                                    new MeshData.SortState(decodeSortingPoints(draw), draw.indexType());
                            indexView.position(draw.indexOffset);
                            sortState.writeSortedIndexBuffer(indexView, draw.quadSorting);
                            draw.freeVertexData();
                        }
                    }
                }
                ijwfps$copyStagingToDevice(
                        commandEncoder, stagingBuffer, vertexGpuBuffer, indexGpuBuffer, vertexBufferSize, indexBufferSize);
                return;
            }
        }

        try (GpuBufferSlice.MappedView view = stagingBuffer.slice(0L, stagingBufferSize).map(false, true)) {
            ByteBuffer buffer = view.data();
            for (int i = 0, n = draws.size(); i < n; i++) {
                net.minecraft.client.renderer.StagedVertexBuffer.Draw draw = draws.get(i);
                if (!draw.isEmpty()) {
                    buffer.position(draw.vertexOffset);
                    List<ByteBufferBuilder.Result> slices = draw.vertexBufferSlices;
                    for (int s = 0, sn = slices.size(); s < sn; s++) {
                        buffer.put(slices.get(s).byteBuffer());
                    }
                }
            }
            for (int i = 0, n = draws.size(); i < n; i++) {
                net.minecraft.client.renderer.StagedVertexBuffer.Draw draw = draws.get(i);
                if (!draw.isEmpty()) {
                    if (indexGpuBuffer != null && draw.quadSorting != null) {
                        MeshData.SortState sortState =
                                new MeshData.SortState(decodeSortingPoints(draw), draw.indexType());
                        buffer.position(vertexBufferSize + draw.indexOffset);
                        sortState.writeSortedIndexBuffer(buffer, draw.quadSorting);
                    }
                    draw.freeVertexData();
                }
            }
        }
        ijwfps$copyStagingToDevice(
                commandEncoder, stagingBuffer, vertexGpuBuffer, indexGpuBuffer, vertexBufferSize, indexBufferSize);
    }

    private static void ijwfps$copyStagingToDevice(
            CommandEncoder commandEncoder,
            GpuBuffer stagingBuffer,
            GpuBuffer vertexGpuBuffer,
            @Nullable GpuBuffer indexGpuBuffer,
            int vertexBufferSize,
            int indexBufferSize) {
        if (commandEncoder instanceof FrontendEncoderAccess frontend
                && !frontend.ijwfps$isInRenderPass()
                && frontend.ijwfps$backend() instanceof VulkanEncoderAccess vulkan) {
            vulkan.ijwfps$copyToBufferNoBarrier(
                    stagingBuffer, 0L, vertexGpuBuffer, 0L, vertexBufferSize);
            if (indexGpuBuffer != null) {
                vulkan.ijwfps$copyToBufferNoBarrier(
                        stagingBuffer, vertexBufferSize, indexGpuBuffer, 0L, indexBufferSize);
            }
            vulkan.ijwfps$emitBufferBarrier();
            return;
        }
        commandEncoder.copyToBuffer(
                stagingBuffer.slice(0L, vertexBufferSize), vertexGpuBuffer.slice(0L, vertexBufferSize));
        if (indexGpuBuffer != null) {
            commandEncoder.copyToBuffer(
                    stagingBuffer.slice(vertexBufferSize, indexBufferSize), indexGpuBuffer.slice(0L, indexBufferSize));
        }
    }
}
