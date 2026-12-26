package com.ijwfps.mixin.d4_render.frame_arena;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Opens and closes {@link IjwfpsRenderFrameArena} around {@link Minecraft#renderFrame(boolean)} inside
 * a {@code try/finally} block so pooled state is always cleaned up even if an exception aborts a frame.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftRenderFrameArenaMixin {
    @WrapMethod(method = "renderFrame")
    private void ijwfps$wrapRenderFrameArena(boolean advanceGameTime, Operation<Void> original) {
        IjwfpsRenderFrameArena.beginFrame();
        try {
            original.call(advanceGameTime);
        } finally {
            IjwfpsRenderFrameArena.endFrame();
        }
    }
}
