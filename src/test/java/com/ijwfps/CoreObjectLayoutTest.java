package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.v5.HardwareProfile;
import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import com.ijwfps.core.collections.SingleItemIterator;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import org.openjdk.jol.info.ClassLayout;

/**
 * Verifies compact object footprints for hot Layer-1 and Minecraft data structures under BOTH
 * third-party G1GC ({@code test}) and Mojang's official Java 25 ZGC + CompactObjectHeaders flags
 * ({@code testZgc}) using OpenJDK JOL.
 */
final class CoreObjectLayoutTest {
    @Test
    void coreDataStructuresMaintainCompactInstanceSizesAcrossG1AndZgc() {
        HardwareProfile jvm = HardwareProfile.probeJvmOnly();
        String expectedProfile = System.getProperty("ijwfps.gcProfile", "");
        if ("ZGC_OFFICIAL".equals(expectedProfile)) {
            assertEquals(HardwareProfile.GcKind.ZGC, jvm.gcKind(), "testZgc must run under ZGC");
            assertTrue(jvm.compactObjectHeaders(), "testZgc must enable -XX:+UseCompactObjectHeaders");
        } else if ("G1_LEGACY".equals(expectedProfile)) {
            assertEquals(HardwareProfile.GcKind.G1, jvm.gcKind(), "test must run under G1GC");
        }

        long smallMapBytes = ClassLayout.parseClass(IjwfpsSmallTagMap.class).instanceSize();
        long singleIterBytes = ClassLayout.parseClass(SingleItemIterator.class).instanceSize();
        long descScratchBytes = ClassLayout.parseClass(DescriptorScratch.class).instanceSize();
        long blitScratchBytes = ClassLayout.parseClass(SurfaceBlitScratch.class).instanceSize();
        long visSetBytes = ClassLayout.parseClass(VisibilitySet.class).instanceSize();
        long blockStateBytes = ClassLayout.parseClass(BlockState.class).instanceSize();

        System.out.printf(
                "[Dual-GC JOL] gc=%s compactHeaders=%s | IjwfpsSmallTagMap=%dB SingleItemIterator=%dB "
                        + "DescriptorScratch=%dB SurfaceBlitScratch=%dB VisibilitySet=%dB BlockState=%dB%n",
                jvm.gcKind(),
                jvm.compactObjectHeaders(),
                smallMapBytes,
                singleIterBytes,
                descScratchBytes,
                blitScratchBytes,
                visSetBytes,
                blockStateBytes);

        // Under ZGC, CompressedOops are disabled (8B references vs 4B under G1), while
        // CompactObjectHeaders shrinks headers from 12B/16B to 8B. Enforce tight GC-specific caps.
        if (jvm.isZgc()) {
            assertTrue(smallMapBytes <= 48, "IjwfpsSmallTagMap grew beyond 48B under ZGC: " + smallMapBytes);
            assertTrue(singleIterBytes <= 24, "SingleItemIterator grew beyond 24B under ZGC: " + singleIterBytes);
        } else {
            assertTrue(smallMapBytes <= 32, "IjwfpsSmallTagMap grew beyond 32B under G1: " + smallMapBytes);
            assertTrue(singleIterBytes <= 24, "SingleItemIterator grew beyond 24B under G1: " + singleIterBytes);
        }
        assertTrue(descScratchBytes > 0 && blitScratchBytes > 0);
        assertTrue(visSetBytes > 0 && blockStateBytes > 0);
    }
}
