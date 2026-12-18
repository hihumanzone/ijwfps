package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.vulkan.BufferViewCache;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.FrameDescriptorCache;
import com.ijwfps.core.vulkan.IjwfpsVulkanBarriers;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.lwjgl.vulkan.KHRSynchronization2;

class DescriptorCacheTest {
    @Test
    void scratchSupportsMultipleBuffersImagesTexelsAndGrowth() {
        DescriptorScratch scratch = new DescriptorScratch();
        try {
            var writes = scratch.prepareWriteSets(24);
            assertEquals(24, writes.limit());
            for (int i = 0; i < 8; i++) {
                var b = scratch.nextBufferInfo(100L + i, i * 64L, 256L);
                assertEquals(100L + i, b.get(0).buffer());
                var img = scratch.nextImageInfo(200L + i, 300L + i, 1);
                assertEquals(200L + i, img.get(0).sampler());
                assertEquals(1, img.get(0).imageLayout());
                var tv = scratch.nextTexelViewPtr(400L + i);
                assertEquals(400L + i, tv.get(0));
            }
            scratch.prepareWriteSets(4);
            assertEquals(999L, scratch.nextBufferInfo(999L, 0L, 64L).get(0).buffer());
            assertEquals(888L, scratch.nextImageInfo(888L, 777L, 1).get(0).sampler());
            assertEquals(666L, scratch.nextTexelViewPtr(666L).get(0));
        } finally {
            scratch.free();
        }
    }

    @Test
    void cachesPerSubmitDescriptorsAndCapsTransientViewsCleanly() {
        FrameDescriptorCache cache = new FrameDescriptorCache(128, 32);
        long[] keyA = new long[] {11L, 0L, 256L, 22L, 33L, 0L};
        int hashA = FrameDescriptorCache.computeDescriptorHash(777L, 2, keyA);
        cache.insertDescriptorSet(777L, 2, hashA, keyA, 4242L);
        assertEquals(4242L, cache.findDescriptorSet(777L, 2, hashA, keyA));

        long[] keyB = new long[] {11L, 256L, 256L, 22L, 33L, 0L};
        int hashB = FrameDescriptorCache.computeDescriptorHash(777L, 2, keyB);
        assertEquals(0L, cache.findDescriptorSet(777L, 2, hashB, keyB));

        for (int i = 0; i < 32; i++) {
            assertTrue(cache.insertTransientBufferView(99L, i * 64L, 64L, 100, 8000L + i));
        }
        assertFalse(cache.insertTransientBufferView(99L, 32 * 64L, 64L, 100, 8999L));
        assertEquals(32, cache.transientViewCount());
        assertEquals(8001L, cache.findTransientBufferView(99L, 64L, 64L, 100));

        List<Long> destroyed = new ArrayList<>();
        cache.endSubmit(destroyed::add);
        assertEquals(0, cache.descriptorSetCount());
        assertEquals(0, cache.transientViewCount());
        assertEquals(32, destroyed.size());
        assertEquals(0L, cache.findDescriptorSet(777L, 2, hashA, keyA));
    }

    @Test
    void persistentBufferViewCacheIsBoundedAtSixteenEntries() {
        BufferViewCache viewCache = new BufferViewCache();
        for (int i = 0; i < BufferViewCache.MAX_ENTRIES; i++) {
            assertTrue(viewCache.put(i * 64L, 64L, 42, 1000L + i));
        }
        assertTrue(viewCache.isFull());
        assertFalse(viewCache.put(16 * 64L, 64L, 42, 9999L));
        assertEquals(BufferViewCache.MAX_ENTRIES, viewCache.size());
        assertEquals(1007L, viewCache.find(7 * 64L, 64L, 42));

        List<Long> freed = new ArrayList<>();
        viewCache.destroyAll(freed::add);
        assertEquals(BufferViewCache.MAX_ENTRIES, freed.size());
        assertEquals(0, viewCache.size());
        assertFalse(viewCache.isFull());
    }

    @Test
    void scopedBarriersIncludeSpecRequiredMasksWithoutAllCommandsOrRopStall() {
        assertTrue((IjwfpsVulkanBarriers.BUFFER_DST_STAGE
                        & KHRSynchronization2.VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT_KHR)
                != 0L);
        assertTrue((IjwfpsVulkanBarriers.BUFFER_DST_ACCESS
                        & KHRSynchronization2.VK_ACCESS_2_INDIRECT_COMMAND_READ_BIT_KHR)
                != 0L);
        assertTrue((IjwfpsVulkanBarriers.BUFFER_DST_ACCESS
                        & KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR)
                != 0L);
        assertEquals(
                0L,
                IjwfpsVulkanBarriers.BUFFER_DST_STAGE
                        & (KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR
                                | KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT_KHR
                                | KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR));

        assertTrue((IjwfpsVulkanBarriers.READBACK_DST_STAGE
                        & KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR)
                != 0L);
        assertTrue((IjwfpsVulkanBarriers.READBACK_DST_ACCESS
                        & KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT_KHR)
                != 0L);
        assertTrue((IjwfpsVulkanBarriers.READBACK_DST_ACCESS
                        & KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT_KHR)
                != 0L);
    }
}
