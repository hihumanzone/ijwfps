package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.noise.PerlinTables;
import org.junit.jupiter.api.Test;

final class WorldgenStructuresParityTest {
    @Test
    void wrapHandlesFarlandsThresholdProperly() {
        assertEquals(0.0, PerlinTables.wrap(0.0));
        assertEquals(-100.25, PerlinTables.wrap(-100.25));
        assertEquals(16777215.5, PerlinTables.wrap(16777215.5));
        assertEquals(0.0, PerlinTables.wrap(3.3554432E7));
    }
}
