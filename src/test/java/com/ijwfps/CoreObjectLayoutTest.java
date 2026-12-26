package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import com.ijwfps.core.collections.SingleItemIterator;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import org.junit.jupiter.api.Test;
import org.openjdk.jol.info.ClassLayout;

/**
 * Verifies compact object footprints for hot Layer-1 data structures using OpenJDK JOL.
 */
final class CoreObjectLayoutTest {
    @Test
    void coreDataStructuresMaintainCompactInstanceSizes() {
        long smallMapBytes = ClassLayout.parseClass(IjwfpsSmallTagMap.class).instanceSize();
        long singleIterBytes = ClassLayout.parseClass(SingleItemIterator.class).instanceSize();
        long descScratchBytes = ClassLayout.parseClass(DescriptorScratch.class).instanceSize();
        long blitScratchBytes = ClassLayout.parseClass(SurfaceBlitScratch.class).instanceSize();

        assertTrue(smallMapBytes <= 32, "IjwfpsSmallTagMap grew beyond 32B: " + smallMapBytes);
        assertTrue(singleIterBytes <= 24, "SingleItemIterator grew beyond 24B: " + singleIterBytes);
        assertTrue(descScratchBytes > 0 && blitScratchBytes > 0);
    }
}
