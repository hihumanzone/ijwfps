package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.IjwfpsUniformMapPool;
import com.ijwfps.core.vulkan.IjwfpsVulkanBarriers;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.lwjgl.vulkan.KHRSynchronization2;

final class VulkanM2HelpersTest {
    @Test
    void uniformMapPoolReusesAndClearsMaps() {
        HashMap<String, Object> m1 = IjwfpsUniformMapPool.acquire();
        m1.put("Globals", new Object());
        IjwfpsUniformMapPool.release(m1);

        HashMap<String, Object> m2 = IjwfpsUniformMapPool.acquire();
        assertEquals(0, m2.size());
    }

    @Test
    void descriptorScratchBufferCopyAndBarriersAreConsistent() {
        DescriptorScratch scratch = new DescriptorScratch();
        try {
            var copy = scratch.bufferCopy(64L, 128L, 512L);
            assertEquals(64L, copy.srcOffset());
            assertEquals(128L, copy.dstOffset());
            assertEquals(512L, copy.size());
            assertNotEquals(0L, IjwfpsVulkanBarriers.BUFFER_DST_STAGE);
            assertNotEquals(
                    KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT_KHR,
                    IjwfpsVulkanBarriers.BUFFER_DST_STAGE);
        } finally {
            scratch.free();
        }
    }
}
