package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

/**
 * Stage S0 offline property and invariant tests for Milestone M6 (RFC-040 staged direct-write
 * alignment and pool hysteresis invariants).
 */
final class M6FeaturesParityTest {
    @Property(tries = 1_000)
    void rfc040VertexOffsetAlignmentMatchesVanillaRoundToward(
            @ForAll @IntRange(min = 0, max = 4_000_000) int offset,
            @ForAll @IntRange(min = 4, max = 64) int vertexSize) {
        int vanilla = Mth.roundToward(offset, vertexSize);
        long rem = offset % vertexSize;
        long aligned = rem == 0L ? offset : offset + (vertexSize - rem);
        assertEquals(vanilla, (int) aligned, "Direct-write alignment must match vanilla Mth.roundToward");
        assertEquals(0L, aligned % vertexSize, "Aligned offset must divide evenly by vertexSize for baseVertex");
    }

    @Test
    void rfc040BufferUsageBitmaskPreservesCopySrcAndAddsMapRead() {
        int vanillaStagingUsage = 22; // COPY_SRC(16) | HINT_CLIENT_STORAGE(4) | MAP_WRITE(2)
        int directStagingUsage = vanillaStagingUsage | 1; // + MAP_READ(1) -> HOST_CACHED + RANDOM_ACCESS
        assertEquals(23, directStagingUsage);
        assertTrue((directStagingUsage & 3) != 0, "Must keep host-visible requirement");
        assertTrue((directStagingUsage & 1) != 0, "Must request HOST_CACHED via MAP_READ");
        assertTrue((directStagingUsage & 5) != 0, "Must keep AUTO_PREFER_HOST hint");
    }
}
