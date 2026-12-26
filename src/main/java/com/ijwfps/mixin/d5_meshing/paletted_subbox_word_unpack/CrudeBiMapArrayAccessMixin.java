package com.ijwfps.mixin.d5_meshing.paletted_subbox_word_unpack;

import com.ijwfps.bridge.chunk.IjwfpsPaletteArrayAccess;
import net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link CrudeIncrementalIntIdentityHashBiMap#byId} (RFC-018). */
@Mixin(CrudeIncrementalIntIdentityHashBiMap.class)
public abstract class CrudeBiMapArrayAccessMixin<K> implements IjwfpsPaletteArrayAccess {
    @Shadow
    private K[] byId;

    @Override
    public Object[] ijwfps$paletteEntries() {
        return this.byId;
    }
}
