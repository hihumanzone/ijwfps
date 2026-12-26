package com.ijwfps.mixin.d5_meshing.paletted_subbox_word_unpack;

import com.ijwfps.bridge.chunk.IjwfpsPaletteArrayAccess;
import net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap;
import net.minecraft.world.level.chunk.HashMapPalette;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link HashMapPalette}'s underlying {@code byId} array (RFC-018). */
@Mixin(HashMapPalette.class)
public abstract class HashMapPaletteArrayAccessMixin<T> implements IjwfpsPaletteArrayAccess {
    @Shadow
    @Final
    private CrudeIncrementalIntIdentityHashBiMap<T> values;

    @Override
    public Object[] ijwfps$paletteEntries() {
        return ((IjwfpsPaletteArrayAccess) this.values).ijwfps$paletteEntries();
    }
}
