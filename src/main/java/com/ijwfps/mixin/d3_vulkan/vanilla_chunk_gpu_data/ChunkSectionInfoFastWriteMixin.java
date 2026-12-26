package com.ijwfps.mixin.d3_vulkan.vanilla_chunk_gpu_data;

import com.mojang.blaze3d.buffers.Std140Builder;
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
 * Replaces per-section {@code Std140Builder} allocations in
 * {@link DynamicGpuData.ChunkSectionInfo#write(ByteBuffer)} with direct native Std140 writes
 * (ivec3 @ +0, float @ +12, ivec2 @ +16 -> 24 bytes).
 */
@Mixin(DynamicGpuData.ChunkSectionInfo.class)
public abstract class ChunkSectionInfoFastWriteMixin {
    @Unique
    private static final boolean NATIVE_LE = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    @Shadow
    @Final
    private int x;

    @Shadow
    @Final
    private int y;

    @Shadow
    @Final
    private int z;

    @Shadow
    @Final
    private float visibility;

    @Shadow
    @Final
    private int bufferStartOffset;

    @Shadow
    @Final
    private int bakedBufferOffset;

    /**
     * @author IJWFPS
     * @reason Direct native Std140 writes without allocating Std140Builder or CallbackInfo per chunk section.
     */
    @Overwrite
    public void write(ByteBuffer buf) {
        if (NATIVE_LE && buf.isDirect() && buf.order() == ByteOrder.LITTLE_ENDIAN) {
            int pos = buf.position();
            if (buf.limit() - pos >= 24) {
                long addr = MemoryUtil.memAddress(buf);
                MemoryUtil.memPutInt(addr, this.x);
                MemoryUtil.memPutInt(addr + 4L, this.y);
                MemoryUtil.memPutInt(addr + 8L, this.z);
                MemoryUtil.memPutFloat(addr + 12L, this.visibility);
                MemoryUtil.memPutInt(addr + 16L, this.bufferStartOffset);
                MemoryUtil.memPutInt(addr + 20L, this.bakedBufferOffset);
                buf.position(pos + 24);
                return;
            }
        }
        Std140Builder.intoBuffer(buf)
                .putIVec3(this.x, this.y, this.z)
                .putFloat(this.visibility)
                .putIVec2(this.bufferStartOffset, this.bakedBufferOffset);
    }
}
