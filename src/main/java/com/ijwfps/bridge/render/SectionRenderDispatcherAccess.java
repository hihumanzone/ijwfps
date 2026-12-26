package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.UberGpuBuffer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;

/**
 * Fast array-indexed lookup into {@code SectionRenderDispatcher#chunkUberBuffers} bypassing
 * {@code RenderSectionBufferSlice} allocation inside {@code LevelRenderer#extractSectionDrawGroups}.
 */
public interface SectionRenderDispatcherAccess {
    UberGpuBuffer<SectionMesh> ijwfps$getVertexUberBuffer(ChunkSectionLayer layer);

    UberGpuBuffer<SectionMesh> ijwfps$getIndexUberBuffer(ChunkSectionLayer layer);
}
