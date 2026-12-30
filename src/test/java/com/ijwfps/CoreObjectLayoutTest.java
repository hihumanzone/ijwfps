package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.v5.HardwareProfile;
import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import com.ijwfps.core.collections.SingleItemIterator;
import com.ijwfps.core.vulkan.DescriptorScratch;
import com.ijwfps.core.vulkan.SurfaceBlitScratch;
import com.sun.management.HotSpotDiagnosticMXBean;
import java.lang.management.ManagementFactory;
import java.util.SortedSet;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import org.openjdk.jol.info.ClassLayout;
import org.openjdk.jol.info.FieldLayout;

/**
 * Verifies compact object footprints for hot Layer-1 and Minecraft data structures under BOTH
 * third-party G1GC ({@code test}) and Mojang's official Java 25 ZGC + CompactObjectHeaders flags
 * ({@code testZgc}) using OpenJDK JOL.
 */
final class CoreObjectLayoutTest {

    /**
     * Computes exact HotSpot instance size from real {@code Unsafe.objectFieldOffset} field layouts
     * aligned to the JVM's true {@code ObjectAlignmentInBytes} VM option.
     *
     * <p>JOL 0.17's {@code VMOptions.pollObjectAlignment()} only queries {@code ObjectAlignmentInBytes}
     * when {@code UseCompressedOops} is true. Under Generational ZGC ({@code UseCompressedOops=false}),
     * JOL 0.17 falls back to {@code HotspotUnsafe.guessAlignment()}, which computes GCD over raw
     * 64-bit colored ZGC pointers and can produce bogus alignments (e.g. 64B or 65536B) on Linux.
     */
    private static long exactInstanceSize(Class<?> clazz, long objectAlignment) {
        ClassLayout layout = ClassLayout.parseClass(clazz);
        SortedSet<FieldLayout> fields = layout.fields();
        long end = layout.headerSize();
        if (!fields.isEmpty()) {
            FieldLayout last = fields.last();
            end = last.offset() + last.size();
        }
        return (end + objectAlignment - 1L) & ~(objectAlignment - 1L);
    }

    private static long queryObjectAlignmentBytes() {
        try {
            HotSpotDiagnosticMXBean diag = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (diag != null) {
                String val = diag.getVMOption("ObjectAlignmentInBytes").getValue();
                long parsed = Long.parseLong(val);
                if (parsed >= 8L && (parsed & (parsed - 1L)) == 0L) {
                    return parsed;
                }
            }
        } catch (Throwable ignored) {
            // Fall back to standard HotSpot 8-byte alignment
        }
        return 8L;
    }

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

        long align = queryObjectAlignmentBytes();
        long smallMapBytes = exactInstanceSize(IjwfpsSmallTagMap.class, align);
        long singleIterBytes = exactInstanceSize(SingleItemIterator.class, align);
        long descScratchBytes = exactInstanceSize(DescriptorScratch.class, align);
        long blitScratchBytes = exactInstanceSize(SurfaceBlitScratch.class, align);
        long visSetBytes = exactInstanceSize(VisibilitySet.class, align);
        long blockStateBytes = exactInstanceSize(BlockState.class, align);

        System.out.printf(
                "[Dual-GC JOL] gc=%s compactHeaders=%s align=%dB | IjwfpsSmallTagMap=%dB SingleItemIterator=%dB "
                        + "DescriptorScratch=%dB SurfaceBlitScratch=%dB VisibilitySet=%dB BlockState=%dB%n",
                jvm.gcKind(),
                jvm.compactObjectHeaders(),
                align,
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
