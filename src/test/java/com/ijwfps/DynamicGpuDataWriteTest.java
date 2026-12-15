package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.buffers.Std140Builder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

final class DynamicGpuDataWriteTest {
    @Test
    void chunkSectionStd140LayoutMatchesNativePutOrder() {
        ByteBuffer expected = MemoryUtil.memAlloc(64).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer actual = MemoryUtil.memAlloc(64).order(ByteOrder.LITTLE_ENDIAN);
        try {
            Std140Builder.intoBuffer(expected)
                    .putIVec3(-128, 64, 512)
                    .putFloat(0.75F)
                    .putIVec2(1024, 2048);

            int pos = actual.position();
            long addr = MemoryUtil.memAddress(actual);
            MemoryUtil.memPutInt(addr, -128);
            MemoryUtil.memPutInt(addr + 4L, 64);
            MemoryUtil.memPutInt(addr + 8L, 512);
            MemoryUtil.memPutFloat(addr + 12L, 0.75F);
            MemoryUtil.memPutInt(addr + 16L, 1024);
            MemoryUtil.memPutInt(addr + 20L, 2048);
            actual.position(pos + 24);

            assertEquals(expected.position(), actual.position());
            for (int i = 0; i < 24; i++) {
                assertEquals(expected.get(i), actual.get(i), "Byte mismatch at offset " + i);
            }
        } finally {
            MemoryUtil.memFree(expected);
            MemoryUtil.memFree(actual);
        }
    }
}
