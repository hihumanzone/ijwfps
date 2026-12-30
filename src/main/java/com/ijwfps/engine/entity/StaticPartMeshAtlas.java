package com.ijwfps.engine.entity;

import com.ijwfps.bridge.v5.IjwfpsInstancedPartAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Single static GPU vertex mega-buffer holding immutable local-space {@link ModelPart} cuboids
 * ({@code 24 B/vertex}: {@code LocalPos 12B + UV0 8B + LocalNormal 4B}) for {@code V5-RFC-015}.
 *
 * <p>Uploads each unique {@code ModelPart}'s local geometry once outside any {@code RenderPass},
 * caches {@code (baseVertex, quadCount, atlasEpoch)} directly on {@code ModelPart}, and closes the
 * GPU buffer deterministically on resource reload, level unload, and shutdown (zero VMA leaks).
 */
public final class StaticPartMeshAtlas {
    public static final int VERTEX_STRIDE_BYTES = 24;
    private static final int MAX_VERTICES = 131_072; // 3 MiB static VRAM cap (~5,460 unique cuboids)
    private static final long BUFFER_BYTES = (long) MAX_VERTICES * VERTEX_STRIDE_BYTES;

    private @Nullable GpuBuffer gpuBuffer;
    private int nextVertex;
    private int uploadedVertex;
    private int atlasEpoch = 1;

    private @Nullable ByteBuffer stagingCpu;
    private int stagingCapacityVerts;

    public int epoch() {
        return this.atlasEpoch;
    }

    public @Nullable GpuBufferSlice fullSlice() {
        GpuBuffer buf = this.gpuBuffer;
        return buf != null && !buf.isClosed() ? buf.slice() : null;
    }

    /**
     * Ensures {@code part} has its local geometry staged in this atlas.
     *
     * @return {@code true} if {@code part} has valid static geometry (or 0 cubes);
     *         {@code false} if {@code part} contains custom subclasses, non-quad polygons, or
     *         exceeds atlas capacity.
     */
    public boolean ensurePartStaged(ModelPart part, IjwfpsInstancedPartAccess access) {
        int ep = access.ijwfps$getInstancedEpoch();
        if (ep == this.atlasEpoch) {
            return access.ijwfps$getInstancedQuadCount() >= 0;
        }
        List<ModelPart.Cube> cubes = part.cubes;
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            access.ijwfps$setInstancedSlice(0, 0, this.atlasEpoch);
            return true;
        }

        int quadCount = countValidQuads(cubes, cubeCount);
        if (quadCount < 0) {
            access.ijwfps$setInstancedSlice(0, -1, this.atlasEpoch);
            return false;
        }
        if (quadCount == 0) {
            access.ijwfps$setInstancedSlice(0, 0, this.atlasEpoch);
            return true;
        }

        int vertCount = quadCount << 2;
        if (this.nextVertex + vertCount > MAX_VERTICES) {
            return false;
        }

        int baseVertex = this.nextVertex;
        int pendingStart = baseVertex - this.uploadedVertex;
        ensureStagingCapacity(pendingStart + vertCount);
        ByteBuffer dst = this.stagingCpu;
        if (dst == null) {
            return false;
        }
        long baseAddr = MemoryUtil.memAddress(dst) + (long) pendingStart * VERTEX_STRIDE_BYTES;
        writePartLocalVertices(cubes, cubeCount, baseAddr);

        this.nextVertex = baseVertex + vertCount;
        access.ijwfps$setInstancedSlice(baseVertex, quadCount, this.atlasEpoch);
        return true;
    }

    /**
     * Flushes any newly staged {@code ModelPart} vertices to the static GPU buffer.
     * MUST be called strictly OUTSIDE any active {@code RenderPass}.
     */
    public boolean flushPendingUploads(CommandEncoder encoder) {
        int pendingVerts = this.nextVertex - this.uploadedVertex;
        if (pendingVerts <= 0) {
            return this.gpuBuffer != null && !this.gpuBuffer.isClosed();
        }
        GpuBuffer buf = this.gpuBuffer;
        if (buf == null || buf.isClosed()) {
            buf = RenderSystem.getDevice()
                    .createBuffer(
                            () -> "IJWFPS Static Entity Part Atlas",
                            GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                            BUFFER_BYTES);
            this.gpuBuffer = buf;
        }
        ByteBuffer src = this.stagingCpu;
        if (src == null) {
            return false;
        }
        int byteLen = pendingVerts * VERTEX_STRIDE_BYTES;
        long dstOffset = (long) this.uploadedVertex * VERTEX_STRIDE_BYTES;
        src.limit(byteLen).position(0);
        encoder.writeToBuffer(buf.slice(dstOffset, byteLen), src);
        this.uploadedVertex = this.nextVertex;
        return true;
    }

    /** Deterministically releases GPU and native staging memory and invalidates all cached slices. */
    public void close() {
        GpuBuffer buf = this.gpuBuffer;
        this.gpuBuffer = null;
        if (buf != null && !buf.isClosed()) {
            buf.close();
        }
        ByteBuffer cpu = this.stagingCpu;
        this.stagingCpu = null;
        this.stagingCapacityVerts = 0;
        if (cpu != null) {
            MemoryUtil.memFree(cpu);
        }
        this.nextVertex = 0;
        this.uploadedVertex = 0;
        int nextEp = this.atlasEpoch + 1;
        this.atlasEpoch = nextEp <= 0 ? 1 : nextEp;
    }

    private void ensureStagingCapacity(int neededVerts) {
        if (this.stagingCpu != null && this.stagingCapacityVerts >= neededVerts) {
            return;
        }
        int newCap = Math.max(4096, Math.max(neededVerts, this.stagingCapacityVerts << 1));
        ByteBuffer oldBuf = this.stagingCpu;
        ByteBuffer newBuf = MemoryUtil.memAlloc(newCap * VERTEX_STRIDE_BYTES).order(ByteOrder.nativeOrder());
        if (oldBuf != null) {
            int copyBytes = (this.nextVertex - this.uploadedVertex) * VERTEX_STRIDE_BYTES;
            if (copyBytes > 0) {
                MemoryUtil.memCopy(MemoryUtil.memAddress(oldBuf), MemoryUtil.memAddress(newBuf), copyBytes);
            }
            MemoryUtil.memFree(oldBuf);
        }
        this.stagingCpu = newBuf;
        this.stagingCapacityVerts = newCap;
    }

    private static int countValidQuads(List<ModelPart.Cube> cubes, int cubeCount) {
        int quads = 0;
        for (int i = 0; i < cubeCount; i++) {
            ModelPart.Cube cube = cubes.get(i);
            if (cube.getClass() != ModelPart.Cube.class) {
                return -1;
            }
            ModelPart.Polygon[] polys = cube.polygons;
            if (polys == null) {
                return -1;
            }
            for (int p = 0; p < polys.length; p++) {
                ModelPart.Polygon poly = polys[p];
                if (poly == null || poly.vertices().length != 4) {
                    return -1;
                }
                quads++;
            }
        }
        return quads;
    }

    /** Packs a unit normal into {@code RGBA8_SNORM} matching vanilla {@code BufferBuilder.setNormal}. */
    public static int packNormalSnorm8(float x, float y, float z) {
        int bx = ((int) (Math.clamp(x, -1.0F, 1.0F) * 127.0F)) & 0xFF;
        int by = ((int) (Math.clamp(y, -1.0F, 1.0F) * 127.0F)) & 0xFF;
        int bz = ((int) (Math.clamp(z, -1.0F, 1.0F) * 127.0F)) & 0xFF;
        return bx | (by << 8) | (bz << 16);
    }

    private static void writePartLocalVertices(List<ModelPart.Cube> cubes, int cubeCount, long dstAddr) {
        long ptr = dstAddr;
        for (int i = 0; i < cubeCount; i++) {
            ModelPart.Polygon[] polys = cubes.get(i).polygons;
            for (int p = 0; p < polys.length; p++) {
                ModelPart.Polygon poly = polys[p];
                Vector3fc norm = poly.normal();
                int packedNorm = packNormalSnorm8(norm.x(), norm.y(), norm.z());
                ModelPart.Vertex[] verts = poly.vertices();
                for (int v = 0; v < 4; v++) {
                    ModelPart.Vertex vert = verts[v];
                    MemoryUtil.memPutFloat(ptr, vert.worldX());
                    MemoryUtil.memPutFloat(ptr + 4L, vert.worldY());
                    MemoryUtil.memPutFloat(ptr + 8L, vert.worldZ());
                    MemoryUtil.memPutFloat(ptr + 12L, vert.u());
                    MemoryUtil.memPutFloat(ptr + 16L, vert.v());
                    MemoryUtil.memPutInt(ptr + 20L, packedNorm);
                    ptr += VERTEX_STRIDE_BYTES;
                }
            }
        }
    }
}
