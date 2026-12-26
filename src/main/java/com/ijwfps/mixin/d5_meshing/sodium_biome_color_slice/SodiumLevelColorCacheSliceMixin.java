package com.ijwfps.mixin.d5_meshing.sodium_biome_color_slice;

import com.ijwfps.bridge.chunk.IjwfpsColorSlice;
import net.caffeinemc.mods.sodium.client.util.color.BoxBlur.ColorBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes package-private {@code LevelColorCache$Slice} fields without requiring access-wideners
 * on optional Sodium classes.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.biome.LevelColorCache$Slice", remap = false)
public abstract class SodiumLevelColorCacheSliceMixin implements IjwfpsColorSlice {
    @Shadow
    @Final
    private ColorBuffer buffer;

    @Shadow
    private long lastPopulateStamp;

    @Override
    public long ijwfps$lastPopulateStamp() {
        return this.lastPopulateStamp;
    }

    @Override
    public void ijwfps$setLastPopulateStamp(long stamp) {
        this.lastPopulateStamp = stamp;
    }

    @Override
    public ColorBuffer ijwfps$colorBuffer() {
        return this.buffer;
    }
}
