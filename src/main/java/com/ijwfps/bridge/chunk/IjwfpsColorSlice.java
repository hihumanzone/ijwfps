package com.ijwfps.bridge.chunk;

import net.caffeinemc.mods.sodium.client.util.color.BoxBlur.ColorBuffer;

/**
 * Internal duck interface for Sodium's package-private {@code LevelColorCache$Slice}.
 */
public interface IjwfpsColorSlice {
    long ijwfps$lastPopulateStamp();

    void ijwfps$setLastPopulateStamp(long stamp);

    ColorBuffer ijwfps$colorBuffer();
}
