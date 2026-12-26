package com.ijwfps.mixin.d4_render.vanilla_chunk_draw;

import com.ijwfps.bridge.render.SectionRenderDispatcherAccess;
import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.blaze3d.vertex.UberGpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates {@code ChunkSectionLayer.values()} array cloning, empty-layer {@code RenderSectionBufferSlice}
 * allocations, redundant {@code indexBuffer} map lookups, and {@code ArrayList.grow()} churn inside vanilla
 * {@link LevelRenderer#extractSectionDrawGroups} (disabled automatically when Sodium is loaded).
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererChunkDrawMixin {
    @Unique
    private static final ChunkSectionLayer[] IJWFPS_LAYERS = ChunkSectionLayer.values();

    @Shadow
    private SectionRenderDispatcher sectionRenderDispatcher;

    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Shadow
    @Final
    private OptionsRenderState optionsRenderState;

    @Unique
    private int ijwfps$lastSectionInfoCount = 256;

    @Unique
    @SuppressWarnings("unchecked")
    private final List<LevelRenderer.ChunkDrawGroup>[] ijwfps$groupListsScratch = new List[IJWFPS_LAYERS.length];

    @Unique
    private final LevelRenderer.ChunkDrawGroup[] ijwfps$lastGroupByLayer =
            new LevelRenderer.ChunkDrawGroup[IJWFPS_LAYERS.length];

    @Unique
    private static boolean ijwfps$matchesGroup(
            LevelRenderer.ChunkDrawGroup group, GpuBuffer vertexBuffer, GpuBuffer indexBuffer, IndexType indexType) {
        if (group.vertexBuffer().buffer() != vertexBuffer || group.indexType() != indexType) {
            return false;
        }
        GpuBufferSlice gIdx = group.indexBuffer();
        return indexBuffer == null ? gIdx == null : (gIdx != null && gIdx.buffer() == indexBuffer);
    }

    @Unique
    private static LevelRenderer.ChunkDrawGroup ijwfps$findMatchingGroup(
            List<LevelRenderer.ChunkDrawGroup> layerGroups,
            GpuBuffer vertexBuffer,
            GpuBuffer indexBuffer,
            IndexType indexType) {
        for (int i = layerGroups.size() - 1; i >= 0; i--) {
            LevelRenderer.ChunkDrawGroup candidate = layerGroups.get(i);
            if (ijwfps$matchesGroup(candidate, vertexBuffer, indexBuffer, indexType)) {
                return candidate;
            }
        }
        return null;
    }

    @Redirect(
            method = {"prepareChunkRenders", "prepareChunkRendersIndirect"},
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;values()[Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;"))
    private ChunkSectionLayer[] ijwfps$cachedSectionLayers() {
        return IJWFPS_LAYERS;
    }

    @Redirect(
            method = {"prepareChunkRenders", "prepareChunkRendersIndirect"},
            at = @At(value = "NEW", target = "java/util/ArrayList", ordinal = 0))
    private <E> ArrayList<E> ijwfps$presizeSectionInfosList() {
        return new ArrayList<>(Math.max(64, this.ijwfps$lastSectionInfoCount));
    }

    /**
     * @author IJWFPS
     * @reason Eliminates per-layer empty allocations and batches vanilla draw groups safely per layer without hash collisions.
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    private int extractSectionDrawGroups(
            boolean sortTranslucent,
            List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
            Map<ChunkSectionLayer, List<LevelRenderer.ChunkDrawGroup>> drawGroups) {
        int maxIndexCount = 0;
        SectionRenderDispatcher dispatcher = this.sectionRenderDispatcher;
        if (dispatcher == null) {
            return 0;
        }

        final ChunkSectionLayer[] layers = IJWFPS_LAYERS;
        final int layerCount = layers.length;
        final List<LevelRenderer.ChunkDrawGroup>[] groupLists = this.ijwfps$groupListsScratch;
        final LevelRenderer.ChunkDrawGroup[] lastGroups = this.ijwfps$lastGroupByLayer;
        SectionRenderDispatcherAccess access = (SectionRenderDispatcherAccess) dispatcher;
        for (int li = 0; li < layerCount; li++) {
            groupLists[li] = drawGroups.get(layers[li]);
            lastGroups[li] = null;
        }

        int texelBlockSize = BindGroupLayouts.TERRAIN_VERTEX_TEXEL_FORMAT.blockSize();

        dispatcher.lock();
        try {
            long fadeMs = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
            long nowMs = Util.getMillis();

            ObjectArrayList<SectionRenderDispatcher.RenderSection> visible = this.visibleSections;
            int visibleCount = visible.size();
            for (int si = 0; si < visibleCount; si++) {
                SectionRenderDispatcher.RenderSection section = visible.get(si);
                SectionMesh mesh = section.getSectionMesh();
                if (!mesh.hasRenderableLayers()) {
                    continue;
                }
                BlockPos origin = null;
                float visibility = 0.0F;
                boolean resolvedOrigin = false;

                for (int li = 0; li < layerCount; li++) {
                    ChunkSectionLayer layer = layers[li];
                    SectionMesh.SectionDraw draw = mesh.getSectionDraw(layer);
                    if (draw == null) {
                        continue;
                    }
                    UberGpuBuffer<SectionMesh> vboUber = access.ijwfps$getVertexUberBuffer(layer);
                    if (vboUber == null) {
                        continue;
                    }
                    TlsfAllocator.Allocation vboAlloc = vboUber.getAllocation(mesh);
                    if (vboAlloc == null) {
                        continue;
                    }

                    boolean customIdx = draw.hasCustomIndexBuffer();
                    GpuBuffer indexBuffer;
                    IndexType indexType;
                    int firstIndex;
                    if (!customIdx) {
                        if (draw.indexCount() > maxIndexCount) {
                            maxIndexCount = draw.indexCount();
                        }
                        indexBuffer = null;
                        indexType = null;
                        firstIndex = 0;
                    } else {
                        UberGpuBuffer<SectionMesh> iboUber = access.ijwfps$getIndexUberBuffer(layer);
                        if (iboUber == null) {
                            continue;
                        }
                        TlsfAllocator.Allocation iboAlloc = iboUber.getAllocation(mesh);
                        if (iboAlloc == null) {
                            continue;
                        }
                        indexBuffer = iboUber.getGpuBuffer(iboAlloc);
                        if (indexBuffer == null) {
                            continue;
                        }
                        indexType = draw.indexType();
                        firstIndex = (int) (iboAlloc.getOffsetFromHeap() / (long) indexType.bytes);
                    }

                    if (!resolvedOrigin) {
                        origin = section.getRenderOrigin();
                        visibility = section.getVisibility(nowMs, fadeMs);
                        resolvedOrigin = true;
                    }

                    GpuBuffer vertexBuffer = vboUber.getGpuBuffer(vboAlloc);
                    long quadCount = Long.divideUnsigned(draw.indexCount(), 6L);
                    long vboOffset = vboAlloc.getOffsetFromHeap();
                    long bakedOffset = vboOffset + quadCount * (long) layer.vertexBufferFaceSize();
                    int bufferStartOffset = (int) Long.divideUnsigned(vboOffset, texelBlockSize);
                    int bakedBufferOffset = (int) Long.divideUnsigned(bakedOffset, texelBlockSize);
                    int sectionInfoIdx = sectionInfos.size();
                    sectionInfos.add(new DynamicGpuData.ChunkSectionInfo(
                            origin.getX(),
                            origin.getY(),
                            origin.getZ(),
                            visibility,
                            bufferStartOffset,
                            bakedBufferOffset));

                    List<LevelRenderer.ChunkDrawGroup> layerGroups = groupLists[li];
                    LevelRenderer.ChunkDrawGroup group = null;
                    if (layer.translucent() && sortTranslucent) {
                        if (!layerGroups.isEmpty()) {
                            LevelRenderer.ChunkDrawGroup last = layerGroups.getLast();
                            if (ijwfps$matchesGroup(last, vertexBuffer, indexBuffer, indexType)) {
                                group = last;
                            }
                        }
                    } else {
                        LevelRenderer.ChunkDrawGroup cached = lastGroups[li];
                        if (cached != null && ijwfps$matchesGroup(cached, vertexBuffer, indexBuffer, indexType)) {
                            group = cached;
                        } else {
                            group = ijwfps$findMatchingGroup(layerGroups, vertexBuffer, indexBuffer, indexType);
                            if (group != null) {
                                lastGroups[li] = group;
                            }
                        }
                    }

                    if (group == null) {
                        group = new LevelRenderer.ChunkDrawGroup(
                                vertexBuffer.slice(),
                                indexBuffer != null ? indexBuffer.slice() : null,
                                indexType,
                                new ArrayList<>(16));
                        layerGroups.add(group);
                        if (!(layer.translucent() && sortTranslucent)) {
                            lastGroups[li] = group;
                        }
                    }
                    group.draws.add(
                            new DynamicGpuData.IndexedDraw(draw.indexCount(), 1, firstIndex, 0, sectionInfoIdx));
                }
            }
        } finally {
            dispatcher.unlock();
            for (int li = 0; li < layerCount; li++) {
                lastGroups[li] = null;
                groupLists[li] = null;
            }
        }
        this.ijwfps$lastSectionInfoCount = Math.max(this.ijwfps$lastSectionInfoCount, sectionInfos.size());
        return maxIndexCount;
    }
}
