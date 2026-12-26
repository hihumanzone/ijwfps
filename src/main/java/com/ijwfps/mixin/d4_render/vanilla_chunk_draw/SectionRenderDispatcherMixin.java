package com.ijwfps.mixin.d4_render.vanilla_chunk_draw;

import com.ijwfps.bridge.render.SectionRenderDispatcherAccess;
import com.mojang.blaze3d.vertex.UberGpuBuffer;
import java.util.Map;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Exposes flat array-indexed access to per-layer chunk {@link UberGpuBuffer} instances.
 */
@Mixin(SectionRenderDispatcher.class)
public abstract class SectionRenderDispatcherMixin implements SectionRenderDispatcherAccess {
    @Shadow
    @Final
    private Map<ChunkSectionLayer, SectionRenderDispatcher.SectionUberBuffers> chunkUberBuffers;

    @Unique
    private UberGpuBuffer<SectionMesh>[] ijwfps$vboByLayer;

    @Unique
    private UberGpuBuffer<SectionMesh>[] ijwfps$iboByLayer;

    @Unique
    @SuppressWarnings("unchecked")
    private void ijwfps$ensureTables() {
        if (this.ijwfps$vboByLayer != null) {
            return;
        }
        ChunkSectionLayer[] layers = ChunkSectionLayer.values();
        UberGpuBuffer<SectionMesh>[] vbos = new UberGpuBuffer[layers.length];
        UberGpuBuffer<SectionMesh>[] ibos = new UberGpuBuffer[layers.length];
        for (int i = 0; i < layers.length; i++) {
            SectionRenderDispatcher.SectionUberBuffers sub = this.chunkUberBuffers.get(layers[i]);
            if (sub != null) {
                vbos[i] = sub.vertexBuffer();
                ibos[i] = sub.indexBuffer();
            }
        }
        this.ijwfps$vboByLayer = vbos;
        this.ijwfps$iboByLayer = ibos;
    }

    @Override
    public UberGpuBuffer<SectionMesh> ijwfps$getVertexUberBuffer(ChunkSectionLayer layer) {
        this.ijwfps$ensureTables();
        return this.ijwfps$vboByLayer[layer.ordinal()];
    }

    @Override
    public UberGpuBuffer<SectionMesh> ijwfps$getIndexUberBuffer(ChunkSectionLayer layer) {
        this.ijwfps$ensureTables();
        return this.ijwfps$iboByLayer[layer.ordinal()];
    }
}
