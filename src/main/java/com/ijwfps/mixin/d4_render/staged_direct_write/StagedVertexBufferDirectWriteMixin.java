package com.ijwfps.mixin.d4_render.staged_direct_write;

import com.ijwfps.bridge.render.IjwfpsBufferResultAccess;
import com.ijwfps.bridge.render.IjwfpsDirectByteBufferAccess;
import com.ijwfps.bridge.vulkan.PersistentMappingHolder;
import com.ijwfps.core.render.StagedVertexUploadHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates the per-frame C-heap to Vulkan staging {@code memCopy} pass inside
 * {@link StagedVertexBuffer} by letting {@link ByteBufferBuilder} write vertices directly into a
 * persistently mapped {@code HOST_VISIBLE | HOST_COHERENT | HOST_CACHED} Vulkan staging buffer
 * acquired from {@code stagingGpuBufferPool} (RFC-040).
 *
 * <p>Runtime circuit-breaker guarantees:
 * <ul>
 *   <li>Requires {@code HOST_VISIBLE | HOST_COHERENT | HOST_CACHED} verified via VMA memory
 *       properties; any non-Vulkan backend or device lacking a cached coherent heap trips the
 *       circuit breaker once and falls back cleanly to {@code render.staged_vertex_upload}.</li>
 *   <li>Any reopened/interleaved draw ({@code slices.size() > 1}) or buffer overflow falls back
 *       seamlessly to the compaction staging upload path while raising the high-water size for
 *       subsequent frames.</li>
 *   <li>Every direct staging buffer is strictly detached on {@link #upload()}, {@link #endDraw()},
 *       {@link #endFrame()}, and {@link #close()} so the CPU never writes to a buffer after
 *       {@code vkCmdCopyBuffer} submission (0 Vulkan SyncVal hazards).</li>
 * </ul>
 */
@Mixin(StagedVertexBuffer.class)
public abstract class StagedVertexBufferDirectWriteMixin {
    @Unique
    private static final Logger IJWFPS_LOGGER = LoggerFactory.getLogger("IJWFPS");

    @Unique
    private static final AtomicBoolean IJWFPS_LOGGED_CIRCUIT_BREAK = new AtomicBoolean(false);

    @Unique
    private static final int IJWFPS_BUFFER_INCREMENT = 262_144;

    @Unique
    private static final int IJWFPS_INITIAL_DIRECT_CAP = 524_288;

    @Unique
    private static final int IJWFPS_INTERLEAVED_MIN_COOLDOWN = 240;

    @Unique
    private static final int IJWFPS_INTERLEAVED_MAX_COOLDOWN = 3600;

    @Shadow
    @Final
    private ByteBufferBuilder stagingBuffer;

    @Shadow
    @Final
    private StagedVertexBuffer.GpuBufferPool stagingGpuBufferPool;

    @Shadow
    @Final
    private List<StagedVertexBuffer.Draw> draws;

    @Shadow
    @Final
    private StagedVertexBuffer.GpuBufferPool vertexBufferPool;

    @Shadow
    @Final
    private StagedVertexBuffer.GpuBufferPool indexBufferPool;

    @Shadow
    private @Nullable GpuBuffer currentVertexBuffer;

    @Shadow
    private @Nullable GpuBuffer currentIndexBuffer;

    @Shadow
    protected abstract void finishLastVertexBuilder();

    @Shadow
    private static CompactVectorArray decodeSortingPoints(StagedVertexBuffer.Draw draw) {
        throw new AssertionError();
    }

    @Unique
    private Supplier<String> ijwfps$labelSupplier;

    @Unique
    private StagedVertexBuffer.@Nullable GpuBufferPool ijwfps$directStagingPool;

    @Unique
    private @Nullable GpuBuffer ijwfps$directStagingBuffer;

    @Unique
    private long ijwfps$directStagingAddr;

    @Unique
    private boolean ijwfps$directActive;

    @Unique
    private boolean ijwfps$hasInterleavedDraw;

    @Unique
    private boolean ijwfps$cycleStarted;

    @Unique
    private boolean ijwfps$directCircuitBroken;

    @Unique
    private int ijwfps$interleavedCooldown;

    @Unique
    private int ijwfps$interleavedBackoff;

    @Unique
    private int ijwfps$highWaterBytes;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initDirectWriteState(Supplier<String> label, int initialCapacity, CallbackInfo ci) {
        this.ijwfps$labelSupplier = label;
        int rounded = Mth.roundToward(Math.max(IJWFPS_BUFFER_INCREMENT, initialCapacity), IJWFPS_BUFFER_INCREMENT);
        this.ijwfps$highWaterBytes = Math.min(rounded, IJWFPS_INITIAL_DIRECT_CAP);
    }

    @Inject(
            method = "getVertexBuilder",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/renderer/StagedVertexBuffer;finishLastVertexBuilder()V",
                            shift = At.Shift.AFTER))
    private void ijwfps$prepareDirectStagingForDraw(StagedVertexBuffer.Draw draw, CallbackInfoReturnable<?> cir) {
        if (!this.ijwfps$cycleStarted) {
            this.ijwfps$cycleStarted = true;
            this.ijwfps$hasInterleavedDraw = false;
            if (!this.ijwfps$directCircuitBroken
                    && this.ijwfps$interleavedCooldown <= 0
                    && (Object) this.stagingBuffer instanceof IjwfpsDirectByteBufferAccess directAccess) {
                GpuDevice device = RenderSystem.getDevice();
                StagedVertexBuffer.GpuBufferPool pool = this.ijwfps$getOrCreateDirectPool();
                GpuBuffer buf = pool.acquire(device, this.ijwfps$highWaterBytes);
                if (buf instanceof PersistentMappingHolder holder
                        && !buf.isClosed()
                        && holder.ijwfps$isHostCachedCoherent()) {
                    long ptr = holder.ijwfps$ensurePersistentAddress();
                    if (ptr != 0L
                            && directAccess.ijwfps$attachExternal(ptr, buf.size(), this::ijwfps$onDirectOverflow)) {
                        this.ijwfps$directStagingBuffer = buf;
                        this.ijwfps$directStagingAddr = ptr;
                        this.ijwfps$directActive = true;
                    }
                } else {
                    this.ijwfps$directCircuitBroken = true;
                    if (IJWFPS_LOGGED_CIRCUIT_BREAK.compareAndSet(false, true)) {
                        IJWFPS_LOGGER.info(
                                "[IJWFPS] render.staged_direct_write: device lacks HOST_VISIBLE|HOST_COHERENT|HOST_CACHED staging heap; using staged copy fallback.");
                    }
                }
            }
        }

        if (this.ijwfps$directActive) {
            if (!draw.vertexBufferSlices.isEmpty()) {
                this.ijwfps$hasInterleavedDraw = true;
            } else if ((Object) this.stagingBuffer instanceof IjwfpsDirectByteBufferAccess directAccess) {
                directAccess.ijwfps$alignWriteOffset(draw.format.getVertexSize());
            }
        }
    }

    @Inject(method = "upload", at = @At("HEAD"), cancellable = true)
    private void ijwfps$uploadZeroCopyDirect(CallbackInfo ci) {
        if (!this.ijwfps$directActive) {
            return;
        }
        if (this.currentVertexBuffer != null) {
            throw new IllegalStateException("Already uploaded");
        }
        if (this.draws.isEmpty()) {
            this.ijwfps$detachDirectBuffer();
            this.ijwfps$cycleStarted = false;
            this.ijwfps$hasInterleavedDraw = false;
            ci.cancel();
            return;
        }

        this.finishLastVertexBuilder();

        // finishLastVertexBuilder() for LINES can trigger resize() -> overflow fallback.
        if (!this.ijwfps$directActive) {
            return;
        }
        if (this.ijwfps$hasInterleavedDraw) {
            this.ijwfps$bumpInterleavedCooldown();
            return;
        }

        GpuBuffer directBuf = this.ijwfps$directStagingBuffer;
        long baseAddr = this.ijwfps$directStagingAddr;
        if (directBuf == null || directBuf.isClosed() || baseAddr == 0L) {
            return;
        }

        List<StagedVertexBuffer.Draw> drawList = this.draws;
        int drawCount = drawList.size();
        int maxVertexEnd = 0;
        int nextIndexOffset = 0;
        boolean hasSortedDraws = false;

        // First validate every non-empty draw is single-slice and properly vertex-size aligned
        for (int i = 0; i < drawCount; i++) {
            StagedVertexBuffer.Draw draw = drawList.get(i);
            if (draw.isEmpty()) {
                continue;
            }
            List<ByteBufferBuilder.Result> slices = draw.vertexBufferSlices;
            if (slices.size() != 1 || !(slices.get(0) instanceof IjwfpsBufferResultAccess acc)) {
                this.ijwfps$bumpInterleavedCooldown();
                return; // Fall through to WC compaction upload
            }
            long off = acc.ijwfps$offset();
            int vertexSize = draw.format.getVertexSize();
            if (off < 0L || (off % vertexSize) != 0L || off + draw.vertexBufferSize > directBuf.size()) {
                this.ijwfps$bumpInterleavedCooldown();
                return; // Fall through to WC compaction upload
            }
            draw.vertexOffset = (int) off;
            int end = draw.vertexOffset + draw.vertexBufferSize;
            if (end > maxVertexEnd) {
                maxVertexEnd = end;
            }
        }

        // Compute index offsets and ensure auto-storage index buffers are sized identically to vanilla
        for (int i = 0; i < drawCount; i++) {
            StagedVertexBuffer.Draw draw = drawList.get(i);
            if (draw.isEmpty()) {
                continue;
            }
            if (draw.quadSorting != null) {
                hasSortedDraws = true;
                IndexType indexType = draw.indexType();
                draw.indexOffset = Mth.roundToward(nextIndexOffset, indexType.bytes);
                nextIndexOffset = draw.indexOffset + draw.indexCount * indexType.bytes;
            } else {
                RenderSystem.AutoStorageIndexBuffer autoIndices =
                        RenderSystem.getSequentialBuffer(draw.primitiveTopology);
                autoIndices.getBuffer(draw.indexCount);
            }
        }

        int vertexBufferSize = maxVertexEnd;
        int indexBufferSize = nextIndexOffset;
        int totalNeeded = vertexBufferSize + indexBufferSize;
        if (totalNeeded > this.ijwfps$highWaterBytes) {
            this.ijwfps$highWaterBytes = Mth.roundToward(totalNeeded, IJWFPS_BUFFER_INCREMENT);
        }

        if (vertexBufferSize != 0) {
            GpuDevice device = RenderSystem.getDevice();
            this.currentVertexBuffer = this.vertexBufferPool.acquire(device, vertexBufferSize);
            this.currentIndexBuffer =
                    indexBufferSize > 0 ? this.indexBufferPool.acquire(device, indexBufferSize) : null;
            CommandEncoder commandEncoder = device.createCommandEncoder();

            if (!hasSortedDraws || this.currentIndexBuffer == null) {
                // Zero-copy opaque/cutout/entity/text/GUI path (0 bytes copied on CPU)
                for (int i = 0; i < drawCount; i++) {
                    StagedVertexBuffer.Draw draw = drawList.get(i);
                    if (!draw.isEmpty()) {
                        draw.freeVertexData();
                    }
                }
                this.ijwfps$detachDirectBuffer();
                StagedVertexUploadHelper.copyStagingToDevice(
                        commandEncoder, directBuf, this.currentVertexBuffer, null, vertexBufferSize, 0);
            } else if ((long) vertexBufferSize + (long) indexBufferSize <= directBuf.size()) {
                // Sorted indices fit in the tail of the same direct staging buffer (0 vertex bytes copied!)
                ijwfps$writeSortedIndicesAndFree(
                        drawList, MemoryUtil.memByteBuffer(baseAddr + vertexBufferSize, indexBufferSize));
                this.ijwfps$detachDirectBuffer();
                StagedVertexUploadHelper.copyStagingToDevice(
                        commandEncoder,
                        directBuf,
                        this.currentVertexBuffer,
                        this.currentIndexBuffer,
                        vertexBufferSize,
                        indexBufferSize);
            } else {
                // Vertices stay 100% zero-copy in directBuf; only sorted indices use a tiny auxiliary staging buffer
                GpuBuffer idxStaging = this.stagingGpuBufferPool.acquire(device, indexBufferSize);
                long idxAddr = idxStaging instanceof PersistentMappingHolder h && !idxStaging.isClosed()
                        ? h.ijwfps$ensurePersistentAddress()
                        : 0L;
                if (idxAddr != 0L) {
                    ijwfps$writeSortedIndicesAndFree(drawList, MemoryUtil.memByteBuffer(idxAddr, indexBufferSize));
                } else {
                    try (GpuBufferSlice.MappedView view =
                            idxStaging.slice(0L, indexBufferSize).map(false, true)) {
                        ijwfps$writeSortedIndicesAndFree(drawList, view.data());
                    }
                }
                this.ijwfps$detachDirectBuffer();
                StagedVertexUploadHelper.copyStagingToDevice(
                        commandEncoder, directBuf, this.currentVertexBuffer, null, vertexBufferSize, 0);
                commandEncoder.copyToBuffer(
                        idxStaging.slice(0L, indexBufferSize), this.currentIndexBuffer.slice(0L, indexBufferSize));
            }
        } else {
            this.ijwfps$detachDirectBuffer();
        }

        this.ijwfps$interleavedBackoff = 0;
        this.ijwfps$cycleStarted = false;
        this.ijwfps$hasInterleavedDraw = false;
        ci.cancel();
    }

    @Inject(method = "upload", at = @At("RETURN"))
    private void ijwfps$cleanupAfterFallbackUpload(CallbackInfo ci) {
        if (this.currentVertexBuffer != null) {
            long total = this.currentVertexBuffer.size()
                    + (this.currentIndexBuffer != null ? this.currentIndexBuffer.size() : 0L);
            if (total > this.ijwfps$highWaterBytes && total <= 64L * 1024L * 1024L) {
                this.ijwfps$highWaterBytes = Mth.roundToward((int) total, IJWFPS_BUFFER_INCREMENT);
            }
        }
        this.ijwfps$detachDirectBuffer();
        this.ijwfps$cycleStarted = false;
        this.ijwfps$hasInterleavedDraw = false;
    }

    @Inject(method = "endDraw", at = @At("HEAD"))
    private void ijwfps$detachOnEndDraw(CallbackInfo ci) {
        this.ijwfps$detachDirectBuffer();
        this.ijwfps$cycleStarted = false;
        this.ijwfps$hasInterleavedDraw = false;
    }

    @Inject(method = "endFrame", at = @At("HEAD"))
    private void ijwfps$detachOnEndFrame(CallbackInfo ci) {
        this.ijwfps$detachDirectBuffer();
        this.ijwfps$cycleStarted = false;
        this.ijwfps$hasInterleavedDraw = false;
        if (this.ijwfps$interleavedCooldown > 0) {
            this.ijwfps$interleavedCooldown--;
        }
        if (this.ijwfps$directStagingPool != null) {
            this.ijwfps$directStagingPool.endFrame(RenderSystem.getDevice());
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$detachOnClose(CallbackInfo ci) {
        this.ijwfps$detachDirectBuffer();
        this.ijwfps$cycleStarted = false;
        this.ijwfps$hasInterleavedDraw = false;
        if (this.ijwfps$directStagingPool != null) {
            this.ijwfps$directStagingPool.close();
            this.ijwfps$directStagingPool = null;
        }
    }

    @Unique
    private StagedVertexBuffer.GpuBufferPool ijwfps$getOrCreateDirectPool() {
        StagedVertexBuffer.GpuBufferPool pool = this.ijwfps$directStagingPool;
        if (pool == null) {
            Supplier<String> lbl = this.ijwfps$labelSupplier;
            // 23 = COPY_SRC (16) | HINT_CLIENT_STORAGE (4) | MAP_WRITE (2) | MAP_READ (1)
            // Requests HOST_VISIBLE | HOST_COHERENT | HOST_CACHED memory while leaving vanilla
            // stagingGpuBufferPool (usage 22) as fast write-combining memory for fallback copies.
            pool = new StagedVertexBuffer.GpuBufferPool(
                    () -> (lbl != null ? lbl.get() : "Staged") + " - DirectStaging", 23);
            this.ijwfps$directStagingPool = pool;
        }
        return pool;
    }

    @Unique
    private static void ijwfps$writeSortedIndicesAndFree(List<StagedVertexBuffer.Draw> drawList, ByteBuffer indexView) {
        for (int i = 0, drawCount = drawList.size(); i < drawCount; i++) {
            StagedVertexBuffer.Draw draw = drawList.get(i);
            if (!draw.isEmpty()) {
                if (draw.quadSorting != null) {
                    MeshData.SortState sortState = new MeshData.SortState(decodeSortingPoints(draw), draw.indexType());
                    indexView.position(draw.indexOffset);
                    sortState.writeSortedIndexBuffer(indexView, draw.quadSorting);
                }
                draw.freeVertexData();
            }
        }
    }

    @Unique
    private void ijwfps$bumpInterleavedCooldown() {
        int next = this.ijwfps$interleavedBackoff <= 0
                ? IJWFPS_INTERLEAVED_MIN_COOLDOWN
                : Math.min(this.ijwfps$interleavedBackoff * 2, IJWFPS_INTERLEAVED_MAX_COOLDOWN);
        this.ijwfps$interleavedBackoff = next;
        this.ijwfps$interleavedCooldown = next;
    }

    @Unique
    private void ijwfps$onDirectOverflow() {
        this.ijwfps$directActive = false;
        this.ijwfps$directStagingBuffer = null;
        this.ijwfps$directStagingAddr = 0L;
    }

    @Unique
    private void ijwfps$detachDirectBuffer() {
        if (this.ijwfps$directActive) {
            this.ijwfps$directActive = false;
        }
        if ((Object) this.stagingBuffer instanceof IjwfpsDirectByteBufferAccess directAccess
                && directAccess.ijwfps$isExternalBacked()) {
            directAccess.ijwfps$detachExternal();
        }
        this.ijwfps$directStagingBuffer = null;
        this.ijwfps$directStagingAddr = 0L;
    }
}
