package com.ijwfps.mixin.d5_meshing.sodium_directional_visgraph;

import com.ijwfps.bridge.chunk.IjwfpsBitArrayWordsAccess;
import net.caffeinemc.mods.sodium.client.util.collections.BitArray;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only accessor exposing {@link BitArray#words} for zero-alloc VisGraph copying (RFC-020). */
@Mixin(value = BitArray.class, remap = false)
public abstract class SodiumBitArrayWordsMixin implements IjwfpsBitArrayWordsAccess {
    @Shadow
    @Final
    private long[] words;

    @Override
    public long[] ijwfps$words() {
        return this.words;
    }
}
