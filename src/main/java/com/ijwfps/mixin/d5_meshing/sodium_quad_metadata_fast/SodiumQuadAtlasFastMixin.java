package com.ijwfps.mixin.d5_meshing.sodium_quad_metadata_fast;

import net.caffeinemc.mods.sodium.client.render.model.SodiumQuadAtlas;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Adds pointer-identity fast paths before {@link Identifier#equals} inside
 * {@link SodiumQuadAtlas#of(Identifier)} (RFC-019).
 */
@Mixin(value = SodiumQuadAtlas.class, remap = false)
public abstract class SodiumQuadAtlasFastMixin {
    @Shadow
    @Final
    private static SodiumQuadAtlas BLOCK;

    @Shadow
    @Final
    private static SodiumQuadAtlas ITEM;

    /**
     * @author IJWFPS
     * @reason Pointer-identity fast path before Identifier.equals for block/item atlas lookups.
     */
    @Overwrite
    @SuppressWarnings("deprecation")
    public static SodiumQuadAtlas of(Identifier id) {
        if (id == TextureAtlas.LOCATION_BLOCKS) {
            return BLOCK;
        }
        if (id == TextureAtlas.LOCATION_ITEMS) {
            return ITEM;
        }
        if (TextureAtlas.LOCATION_BLOCKS.equals(id)) {
            return BLOCK;
        }
        if (TextureAtlas.LOCATION_ITEMS.equals(id)) {
            return ITEM;
        }
        return null;
    }
}
