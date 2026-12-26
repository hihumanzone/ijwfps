package com.ijwfps.mixin.d1_boot.texture_mipmap_copy_fast;

import com.ijwfps.core.assets.TextureFastOps;
import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces per-pixel {@code getPixelABGR}/{@code setPixelABGR} loops in
 * {@link NativeImage#copyRect(NativeImage, int, int, int, int, int, int, boolean, boolean)} with
 * row-wise {@code MemoryUtil.memCopy} when {@code !swapX}, both images are allocated RGBA buffers,
 * bounds are valid, and source/target rectangles do not overlap on the same image (RFC-038).
 */
@Mixin(NativeImage.class)
public abstract class NativeImageCopyRectFastMixin {
    @Shadow
    @Final
    private int width;

    @Shadow
    @Final
    private int height;

    @Inject(
            method = "copyRect(Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIZZ)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ijwfps$fastCopyRect(
            NativeImage target,
            int sourceX,
            int sourceY,
            int targetX,
            int targetY,
            int sizeX,
            int sizeY,
            boolean swapX,
            boolean swapY,
            CallbackInfo ci) {
        if (swapX || sizeX <= 0 || sizeY <= 0) {
            return;
        }
        NativeImage self = (NativeImage) (Object) this;
        if (self.format != NativeImage.Format.RGBA || target.format != NativeImage.Format.RGBA) {
            return;
        }
        if (self.pixels == 0L || target.pixels == 0L) {
            return;
        }
        if (sourceX < 0
                || sourceY < 0
                || targetX < 0
                || targetY < 0
                || sourceX + sizeX > this.width
                || sourceY + sizeY > this.height
                || targetX + sizeX > target.getWidth()
                || targetY + sizeY > target.getHeight()) {
            return;
        }
        if (self == target
                && sourceX < targetX + sizeX
                && targetX < sourceX + sizeX
                && sourceY < targetY + sizeY
                && targetY < sourceY + sizeY) {
            // Self-overlapping copy: fall back to vanilla pixel-by-pixel order for 100% parity
            return;
        }
        TextureFastOps.copyRectRgbaNoSwapX(
                self.pixels,
                this.width,
                target.pixels,
                target.getWidth(),
                sourceX,
                sourceY,
                targetX,
                targetY,
                sizeX,
                sizeY,
                swapY);
        ci.cancel();
    }
}
