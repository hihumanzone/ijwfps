package com.ijwfps.mixin.render;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Opens and closes {@link IjwfpsRenderFrameArena} around {@link Minecraft#renderFrame(boolean)} so
 * pooled matrices, mutable glyphs, and entity render states are bound strictly to active frames
 * ({@code V3-B3}, {@code V3-B6}).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftRenderFrameArenaMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void ijwfps$beginRenderFrameArena(boolean advanceGameTime, CallbackInfo ci) {
        IjwfpsRenderFrameArena.beginFrame();
    }

    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void ijwfps$endRenderFrameArena(boolean advanceGameTime, CallbackInfo ci) {
        IjwfpsRenderFrameArena.endFrame();
    }
}
