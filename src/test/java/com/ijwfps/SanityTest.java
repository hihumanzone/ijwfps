package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;

final class SanityTest {
    @Test
    void verifyTargetMinecraftVersion() {
        SharedConstants.tryDetectVersion();
        assertEquals("26.4.1", SharedConstants.getCurrentVersion().name());
    }
}
