package com.ijwfps.mixin.d5_meshing.sodium_quad_metadata_fast;

import java.util.Map;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.caffeinemc.mods.sodium.client.render.model.ItemRenderType;
import net.caffeinemc.mods.sodium.client.render.model.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.model.QuadViewImpl;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates {@code ImmutableCollections$MapN.probe} inside {@link MutableQuadViewImpl#setItemRenderType}
 * (~13.5M calls/3s in {@code W6_mesh_r5}) via identity fast-path checks against vanilla {@link Sheets}
 * singletons, and removes redundant {@code NormI8.unpackX/Y/Z -> NormI8.pack} round-trips inside
 * {@code fromVanillaInternal} (RFC-019).
 */
@Mixin(value = MutableQuadViewImpl.class, remap = false)
public abstract class SodiumQuadMetadataFastMixin extends QuadViewImpl {
    @Shadow
    protected abstract void normalFlags(int flags);

    @Shadow
    public abstract void cachedSprite(TextureAtlasSprite sprite);

    @Redirect(
            method = "setItemRenderType",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object ijwfps$lookupItemRenderTypeFast(Map<?, ?> map, Object key) {
        if (key == Sheets.cutoutBlockItemSheet()) {
            return ItemRenderType.CUTOUT_BLOCK;
        }
        if (key == Sheets.translucentBlockItemSheet()) {
            return ItemRenderType.TRANSLUCENT_BLOCK;
        }
        if (key == Sheets.cutoutItemSheet()) {
            return ItemRenderType.CUTOUT;
        }
        if (key == Sheets.translucentItemSheet()) {
            return ItemRenderType.TRANSLUCENT;
        }
        return map.get(key);
    }

    /**
     * @author IJWFPS
     * @reason Direct quad buffer copy preserving raw packed NormI8 vertex normals without unpack->repack.
     */
    @Overwrite
    private void fromVanillaInternal(BakedQuadView quad) {
        int[] buf = this.data;
        int offset = this.baseIndex + 4; // EncodingFormat.VERTEX_X == 4, vertex stride == 8
        boolean hasNormal = false;
        for (int i = 0; i < 4; i++) {
            buf[offset] = Float.floatToRawIntBits(quad.sodium$getX(i));
            buf[offset + 1] = Float.floatToRawIntBits(quad.sodium$getY(i));
            buf[offset + 2] = Float.floatToRawIntBits(quad.sodium$getZ(i));
            buf[offset + 3] = quad.sodium$getColor(i);
            buf[offset + 4] = Float.floatToRawIntBits(quad.sodium$getTexU(i));
            buf[offset + 5] = Float.floatToRawIntBits(quad.sodium$getTexV(i));
            buf[offset + 6] = quad.sodium$getMaxLightQuad(i);
            int packedNormal = quad.sodium$getVertexNormal(i);
            if (packedNormal != 0) {
                hasNormal = true;
            }
            buf[offset + 7] = packedNormal;
            offset += 8;
        }
        this.isGeometryInvalid = true;
        this.cachedSprite(null);
        this.normalFlags(hasNormal ? 0b1111 : 0);
    }
}
