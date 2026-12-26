package com.ijwfps.mixin.d5_meshing.sodium_biome_color_slice;

import com.ijwfps.bridge.chunk.IjwfpsBiomeSliceAccess;
import com.ijwfps.bridge.chunk.IjwfpsColorSlice;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.caffeinemc.mods.sodium.client.util.color.BoxBlur;
import net.caffeinemc.mods.sodium.client.util.color.BoxBlur.ColorBuffer;
import net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice;
import net.caffeinemc.mods.sodium.client.world.biome.LevelColorCache;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses already-computed Y-slice color buffers inside Sodium's {@link LevelColorCache} when all
 * sections intersecting a horizontal Y-plane have uniform vertical biomes, and hoists single-biome
 * resolution out of the inner XZ color sampling loop.
 */
@Mixin(value = LevelColorCache.class, remap = false)
public abstract class SodiumLevelColorCacheMixin {
    @Shadow
    @Final
    private LevelBiomeSlice biomeData;

    @Shadow
    @Final
    @SuppressWarnings("rawtypes")
    private Reference2ReferenceOpenHashMap slices;

    @Shadow
    private long populateStamp;

    @Shadow
    @Final
    private int blendRadius;

    @Shadow
    @Final
    private ColorBuffer tempColorBuffer;

    @Shadow
    private int minBlockX;

    @Shadow
    private int minBlockY;

    @Shadow
    private int minBlockZ;

    @Shadow
    private int maxBlockX;

    @Shadow
    private int maxBlockZ;

    @Shadow
    @Final
    private int sizeXZ;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$syncBiomeBlendRadius(LevelBiomeSlice biomeData, int blendRadius, CallbackInfo ci) {
        if (biomeData instanceof IjwfpsBiomeSliceAccess access) {
            access.ijwfps$setBlendRadius(this.blendRadius);
        }
    }

    @Inject(method = "updateColorBuffers", at = @At("HEAD"), cancellable = true)
    private void ijwfps$fastUpdateColorBuffers(
            int relY, ColorResolver resolver, @Coerce Object sliceObj, CallbackInfo ci) {
        if (!(this.biomeData instanceof IjwfpsBiomeSliceAccess biomeAccess)
                || !(sliceObj instanceof IjwfpsColorSlice targetSlice)) {
            return;
        }
        int secY = (this.minBlockY + relY - biomeAccess.ijwfps$blockY()) >> 4;
        if (biomeAccess.ijwfps$isUniformPlaneY(secY)) {
            Object[] allSlices = (Object[]) this.slices.get(resolver);
            if (allSlices != null) {
                long stamp = this.populateStamp;
                for (int otherRelY = 0; otherRelY < allSlices.length; otherRelY++) {
                    if (((this.minBlockY + otherRelY - biomeAccess.ijwfps$blockY()) >> 4) == secY) {
                        IjwfpsColorSlice candidate = (IjwfpsColorSlice) allSlices[otherRelY];
                        if (candidate != null
                                && candidate != targetSlice
                                && candidate.ijwfps$lastPopulateStamp() == stamp) {
                            int[] src = candidate.ijwfps$colorBuffer().data;
                            int[] dst = targetSlice.ijwfps$colorBuffer().data;
                            System.arraycopy(src, 0, dst, 0, dst.length);
                            targetSlice.ijwfps$setLastPopulateStamp(stamp);
                            ci.cancel();
                            return;
                        }
                    }
                }
            }
        }

        Holder<Biome> globalBiomeHolder = biomeAccess.ijwfps$singleGlobalBiome();
        if (globalBiomeHolder != null) {
            Biome singleBiome = globalBiomeHolder.value();
            int minZ = this.minBlockZ - this.blendRadius;
            int minX = this.minBlockX - this.blendRadius;
            int maxZ = this.maxBlockZ + this.blendRadius;
            int maxX = this.maxBlockX + this.blendRadius;
            ColorBuffer buffer = targetSlice.ijwfps$colorBuffer();

            for (int blockZ = minZ; blockZ <= maxZ; blockZ++) {
                int relZ = blockZ - minZ;
                for (int blockX = minX; blockX <= maxX; blockX++) {
                    buffer.set(blockX - minX, relZ, resolver.getColor(singleBiome, blockX, blockZ));
                }
            }

            if (this.blendRadius > 0) {
                BoxBlur.blur(buffer.data, this.tempColorBuffer.data, this.sizeXZ, this.sizeXZ, this.blendRadius);
            }
            targetSlice.ijwfps$setLastPopulateStamp(this.populateStamp);
            ci.cancel();
        }
    }
}
