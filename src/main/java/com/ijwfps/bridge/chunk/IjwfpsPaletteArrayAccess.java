package com.ijwfps.bridge.chunk;

import org.jspecify.annotations.Nullable;

/**
 * Exposes the backing {@code Object[]} entry table of array-backed {@link net.minecraft.world.level.chunk.Palette}
 * implementations ({@code LinearPalette}, {@code HashMapPalette}, and {@code LithiumHashPalette})
 * for zero-virtual-dispatch sub-box unpacking (RFC-018).
 */
public interface IjwfpsPaletteArrayAccess {
    Object @Nullable [] ijwfps$paletteEntries();
}
