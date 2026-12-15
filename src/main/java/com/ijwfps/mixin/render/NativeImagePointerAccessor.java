package com.ijwfps.mixin.render;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the native pixel buffer pointer inside {@code NativeImage} for zero-copy mipmap processing.
 */
@Mixin(NativeImage.class)
public interface NativeImagePointerAccessor {
    @Accessor("pixels")
    long ijwfps$getPixelsPtr();
}
