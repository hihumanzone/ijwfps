package com.ijwfps.mixin.d3_vulkan.vanilla_chunk_gpu_data;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.DynamicGpuData;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Fast-path native writes for {@link DynamicGpuData.IndexedDraw#write(ByteBuffer)}, bypassing per-int
 * bounds checking and endianness checks on little-endian direct Vulkan staging buffers.
 */
@Mixin(DynamicGpuData.IndexedDraw.class)
public abstract class IndexedDrawFastWriteMixin {
    @Unique
    private static final boolean NATIVE_LE = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    @Shadow
    @Final
    private int indexCount;

    @Shadow
    @Final
    private int instanceCount;

    @Shadow
    @Final
    private int firstIndex;

    @Shadow
    @Final
    private int baseVertex;

    @Shadow
    @Final
    private int baseInstance;

    /**
     * @author IJWFPS
     * @reason Direct native memPutInt batching without per-int bounds/endianness checks or CallbackInfo allocation.
     */
    @Overwrite
    public void write(ByteBuffer buf) {
        if (NATIVE_LE && buf.isDirect() && buf.order() == ByteOrder.LITTLE_ENDIAN) {
            int pos = buf.position();
            if (buf.limit() - pos >= 20) {
                long addr = MemoryUtil.memAddress(buf);
                MemoryUtil.memPutInt(addr, this.indexCount);
                MemoryUtil.memPutInt(addr + 4L, this.instanceCount);
                MemoryUtil.memPutInt(addr + 8L, this.firstIndex);
                MemoryUtil.memPutInt(addr + 12L, this.baseVertex);
                MemoryUtil.memPutInt(addr + 16L, this.baseInstance);
                buf.position(pos + 20);
                return;
            }
        }
        buf.putInt(this.indexCount)
                .putInt(this.instanceCount)
                .putInt(this.firstIndex)
                .putInt(this.baseVertex)
                .putInt(this.baseInstance);
    }
}
