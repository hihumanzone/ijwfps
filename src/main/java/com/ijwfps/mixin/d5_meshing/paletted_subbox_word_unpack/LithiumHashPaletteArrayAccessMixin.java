package com.ijwfps.mixin.d5_meshing.paletted_subbox_word_unpack;

import com.ijwfps.bridge.chunk.IjwfpsPaletteArrayAccess;
import net.caffeinemc.mods.lithium.common.world.chunk.LithiumHashPalette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link LithiumHashPalette#entries} for sub-box unpacking (RFC-018). */
@Mixin(value = LithiumHashPalette.class, remap = false)
public abstract class LithiumHashPaletteArrayAccessMixin<T> implements IjwfpsPaletteArrayAccess {
    @Shadow
    private T[] entries;

    @Override
    public Object[] ijwfps$paletteEntries() {
        return this.entries;
    }
}
