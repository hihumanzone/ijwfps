package com.ijwfps.mixin.d4_render.vanilla_buffer_builder;

import com.ijwfps.bridge.render.BufferBuilderBatchWriter;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.util.ARGB;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Keeps {@link BufferBuilder}'s hot per-vertex path small enough to inline cleanly by moving the cold
 * {@code IntStream} error formatting out of {@code endLastVertex()} and adding direct batch reservation for cubes.
 */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderFastMixin implements BufferBuilderBatchWriter {
    @Shadow
    @Final
    private static boolean IS_LITTLE_ENDIAN;

    @Shadow
    @Final
    private static String[] elementNames;

    @Shadow
    @Final
    private ByteBufferBuilder buffer;

    @Shadow
    private long vertexPointer;

    @Shadow
    private int vertices;

    @Shadow
    @Final
    private PrimitiveTopology primitiveTopology;

    @Shadow
    @Final
    private boolean blockFormat;

    @Shadow
    @Final
    private boolean entityFormat;

    @Shadow
    @Final
    private int vertexSize;

    @Shadow
    private int elementsToFill;

    @Shadow
    private boolean building;

    @Shadow
    private static void putVec3f(long ptr, float x, float y, float z) {}

    @Shadow
    private static void putRgba(long ptr, int color) {}

    @Shadow
    private static void putPackedUv(long ptr, int packedUv) {}

    @Shadow
    private static void putNormals(long ptr, float nx, float ny, float nz) {}

    /**
     * @author IJWFPS
     * @reason Moves cold {@code IntStream} diagnostic string construction out of the per-vertex inlineable path.
     */
    @Overwrite
    private void endLastVertex() {
        if (this.vertices != 0 && (this.elementsToFill != 0 || this.primitiveTopology == PrimitiveTopology.LINES)) {
            this.ijwfps$endLastVertexSlow();
        }
    }

    /**
     * @author IJWFPS
     * @reason Keeps the common-case {@code addVertex} / {@code beginVertex} sequence tiny for C2 inlining.
     */
    @Overwrite
    private long beginVertex() {
        if (!this.building) {
            throw new IllegalStateException("Not building!");
        }
        if (this.vertices != 0 && (this.elementsToFill != 0 || this.primitiveTopology == PrimitiveTopology.LINES)) {
            this.ijwfps$endLastVertexSlow();
        }
        int current = this.vertices;
        if (current >= 16777215) {
            throw new IllegalStateException("Trying to write too many vertices (>16777215) into BufferBuilder");
        }
        this.vertices = current + 1;
        long ptr = this.buffer.reserve(this.vertexSize);
        this.vertexPointer = ptr;
        return ptr;
    }

    /**
     * @author IJWFPS
     * @reason Bypasses redundant {@code beginVertex} checks on bulk entity/block vertex emission when safe.
     */
    @Overwrite
    public void addVertex(
            float x,
            float y,
            float z,
            int color,
            float u,
            float v,
            int packedOverlay,
            int packedLight,
            float nx,
            float ny,
            float nz) {
        if (this.entityFormat) {
            long ptr = this.ijwfps$fastOrSlowVertex();
            if (IS_LITTLE_ENDIAN) {
                MemoryUtil.memPutFloat(ptr, x);
                MemoryUtil.memPutFloat(ptr + 4L, y);
                MemoryUtil.memPutFloat(ptr + 8L, z);
                MemoryUtil.memPutInt(ptr + 12L, ARGB.toABGR(color));
                MemoryUtil.memPutFloat(ptr + 16L, u);
                MemoryUtil.memPutFloat(ptr + 20L, v);
                MemoryUtil.memPutInt(ptr + 24L, packedOverlay);
                MemoryUtil.memPutInt(ptr + 28L, packedLight);
                MemoryUtil.memPutByte(ptr + 32L, BufferBuilderBatchWriter.packNormalComponent(nx));
                MemoryUtil.memPutByte(ptr + 33L, BufferBuilderBatchWriter.packNormalComponent(ny));
                MemoryUtil.memPutByte(ptr + 34L, BufferBuilderBatchWriter.packNormalComponent(nz));
            } else {
                putVec3f(ptr, x, y, z);
                putRgba(ptr + 12L, color);
                MemoryUtil.memPutFloat(ptr + 16L, u);
                MemoryUtil.memPutFloat(ptr + 20L, v);
                putPackedUv(ptr + 24L, packedOverlay);
                putPackedUv(ptr + 28L, packedLight);
                putNormals(ptr + 32L, nx, ny, nz);
            }
            return;
        }
        if (this.blockFormat) {
            long ptr = this.ijwfps$fastOrSlowVertex();
            if (IS_LITTLE_ENDIAN) {
                MemoryUtil.memPutFloat(ptr, x);
                MemoryUtil.memPutFloat(ptr + 4L, y);
                MemoryUtil.memPutFloat(ptr + 8L, z);
                MemoryUtil.memPutInt(ptr + 12L, ARGB.toABGR(color));
                MemoryUtil.memPutFloat(ptr + 16L, u);
                MemoryUtil.memPutFloat(ptr + 20L, v);
                MemoryUtil.memPutInt(ptr + 24L, packedLight);
            } else {
                putVec3f(ptr, x, y, z);
                putRgba(ptr + 12L, color);
                MemoryUtil.memPutFloat(ptr + 16L, u);
                MemoryUtil.memPutFloat(ptr + 20L, v);
                putPackedUv(ptr + 24L, packedLight);
            }
            return;
        }
        this.ijwfps$addVertexFallback(x, y, z, color, u, v, packedOverlay, packedLight, nx, ny, nz);
    }

    @Override
    public long ijwfps$reserveEntityBatch(int vertexCount) {
        if (!this.building
                || !this.entityFormat
                || this.vertexSize != 36
                || this.elementsToFill != 0
                || this.primitiveTopology == PrimitiveTopology.LINES
                || vertexCount <= 0) {
            return 0L;
        }
        int current = this.vertices;
        if (current + vertexCount > 16777215) {
            return 0L;
        }
        long ptr = this.buffer.reserve(vertexCount * 36);
        this.vertices = current + vertexCount;
        this.vertexPointer = ptr + (long) ((vertexCount - 1) * 36);
        return ptr;
    }

    @Unique
    private long ijwfps$fastOrSlowVertex() {
        int current = this.vertices;
        if (!this.building
                || this.elementsToFill != 0
                || this.primitiveTopology == PrimitiveTopology.LINES
                || current >= 16777215) {
            return this.beginVertex();
        }
        this.vertices = current + 1;
        long ptr = this.buffer.reserve(this.vertexSize);
        this.vertexPointer = ptr;
        return ptr;
    }

    @Unique
    private void ijwfps$endLastVertexSlow() {
        if (this.elementsToFill != 0) {
            String missing = IntStream.range(0, elementNames.length)
                    .filter(idx -> (this.elementsToFill & (1 << idx)) != 0)
                    .mapToObj(idx -> elementNames[idx])
                    .collect(Collectors.joining(", "));
            throw new IllegalStateException("Not filled all elements of the vertex: " + missing);
        }
        if (this.primitiveTopology == PrimitiveTopology.LINES) {
            long ptr = this.buffer.reserve(this.vertexSize);
            MemoryUtil.memCopy(ptr - (long) this.vertexSize, ptr, (long) this.vertexSize);
            this.vertices++;
        }
    }

    @Unique
    private void ijwfps$addVertexFallback(
            float x,
            float y,
            float z,
            int color,
            float u,
            float v,
            int packedOverlay,
            int packedLight,
            float nx,
            float ny,
            float nz) {
        BufferBuilder self = (BufferBuilder) (Object) this;
        self.addVertex(x, y, z);
        self.setColor(color);
        self.setUv(u, v);
        self.setOverlay(packedOverlay);
        self.setLight(packedLight);
        self.setNormal(nx, ny, nz);
    }
}
