package com.ijwfps.mixin.d1_boot.texture_mipmap_copy_fast;

import com.ijwfps.core.assets.TextureFastOps;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Accelerates {@link TextureUtil#solidify(NativeImage)} on RGBA images using a pre-sized flat
 * {@code int[w*h]} BFS queue and direct off-heap memory access, eliminating {@code IntArrayFIFOQueue}
 * resizing (~19.6 MiB/reload) and redundant opaque-pixel rewrites (RFC-038).
 */
@Mixin(TextureUtil.class)
public abstract class TextureUtilSolidifyFastMixin {
    @Inject(method = "solidify", at = @At("HEAD"), cancellable = true)
    private static void ijwfps$fastSolidify(NativeImage image, CallbackInfo ci) {
        if (image.format == NativeImage.Format.RGBA && image.pixels != 0L) {
            TextureFastOps.solidifyRgba(image.pixels, image.getWidth(), image.getHeight());
            ci.cancel();
        }
    }
}
