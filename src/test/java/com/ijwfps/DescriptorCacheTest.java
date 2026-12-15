package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.vulkan.BufferViewCache;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.FrameDescriptorCache;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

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
                var img = scratch.nextImageInfo(200L + i, 300L + i, 5);
                assertEquals(200L + i, img.get(0).sampler());
                var tv = scratch.nextTexelViewPtr(400L + i);
                assertEquals(400L + i, tv.get(0));
            }
            // Second frame reuse resets slots cleanly
            scratch.prepareWriteSets(4);
            assertEquals(999L, scratch.nextBufferInfo(999L, 0L, 64L).get(0).buffer());
            assertEquals(888L, scratch.nextImageInfo(888L, 777L, 1).get(0).sampler());
            assertEquals(666L, scratch.nextTexelViewPtr(666L).get(0));
        } finally {
            scratch.free();
        }
    }

    @Test
    void cachesPerSubmitDescriptorsAndDrainsTransientViewsCleanly() {
        FrameDescriptorCache cache = new FrameDescriptorCache(128);
        long[] keyA = new long[] {11L, 0L, 256L, 22L, 33L, 0L};
        int hashA = FrameDescriptorCache.computeDescriptorHash(777L, 2, keyA);
        cache.insertDescriptorSet(777L, 2, hashA, keyA, 4242L);
        assertEquals(4242L, cache.findDescriptorSet(777L, 2, hashA, keyA));

        long[] keyB = new long[] {11L, 256L, 256L, 22L, 33L, 0L};
        int hashB = FrameDescriptorCache.computeDescriptorHash(777L, 2, keyB);
        assertEquals(0L, cache.findDescriptorSet(777L, 2, hashB, keyB));

        cache.insertTransientBufferView(99L, 64L, 128L, 100, 8001L);
        cache.insertTransientBufferView(99L, 128L, 128L, 100, 8002L);
        assertEquals(8001L, cache.findTransientBufferView(99L, 64L, 128L, 100));

        List<Long> destroyed = new ArrayList<>();
        cache.endSubmit(destroyed::add);
        assertEquals(0, cache.descriptorSetCount());
        assertEquals(0, cache.transientViewCount());
        assertEquals(2, destroyed.size());
        assertEquals(0L, cache.findDescriptorSet(777L, 2, hashA, keyA));
    }

    @Test
    void persistentBufferViewCacheHandlesGrowthAndDestroy() {
        BufferViewCache viewCache = new BufferViewCache();
        for (int i = 0; i < 10; i++) {
            viewCache.put(i * 64L, 64L, 42, 1000L + i);
        }
        assertEquals(10, viewCache.size());
        assertEquals(1007L, viewCache.find(7 * 64L, 64L, 42));
        List<Long> freed = new ArrayList<>();
        viewCache.destroyAll(freed::add);
        assertEquals(10, freed.size());
        assertEquals(0, viewCache.size());
    }
}
