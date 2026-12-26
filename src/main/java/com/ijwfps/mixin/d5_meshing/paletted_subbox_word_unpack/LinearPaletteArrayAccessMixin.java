package com.ijwfps.mixin.d5_meshing.paletted_subbox_word_unpack;

import com.ijwfps.bridge.chunk.IjwfpsPaletteArrayAccess;
import net.minecraft.world.level.chunk.LinearPalette;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link LinearPalette}'s backing value array (RFC-018). */
@Mixin(LinearPalette.class)
public abstract class LinearPaletteArrayAccessMixin<T> implements IjwfpsPaletteArrayAccess {
    @Shadow
    @Final
    private T[] values;

    @Override
    public Object[] ijwfps$paletteEntries() {
        return this.values;
    }
}
