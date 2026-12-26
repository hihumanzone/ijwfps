package com.ijwfps.core.render;

import com.ijwfps.bridge.vulkan.VulkanEncoderAccess;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.jspecify.annotations.Nullable;

/**
 * Shared Vulkan Sync2 coalesced staging-to-device copy helper used by both
 * {@code render.staged_vertex_upload} and {@code render.staged_direct_write} (RFC-040).
 */
public final class StagedVertexUploadHelper {
    private StagedVertexUploadHelper() {}

    public static void copyStagingToDevice(
            CommandEncoder commandEncoder,
            GpuBuffer stagingBuffer,
            GpuBuffer vertexGpuBuffer,
            @Nullable GpuBuffer indexGpuBuffer,
            int vertexBufferSize,
            int indexBufferSize) {
        if (commandEncoder instanceof FrontendCommandEncoder frontend
                && !frontend.isInRenderPass()
                && frontend.backend() instanceof VulkanEncoderAccess vulkan) {
            vulkan.ijwfps$copyStagedBuffers(
                    stagingBuffer, vertexGpuBuffer, indexGpuBuffer, vertexBufferSize, indexBufferSize);
            return;
        }
        commandEncoder.copyToBuffer(
                stagingBuffer.slice(0L, vertexBufferSize), vertexGpuBuffer.slice(0L, vertexBufferSize));
        if (indexGpuBuffer != null && indexBufferSize > 0) {
            commandEncoder.copyToBuffer(
                    stagingBuffer.slice(vertexBufferSize, indexBufferSize), indexGpuBuffer.slice(0L, indexBufferSize));
        }
    }
}
