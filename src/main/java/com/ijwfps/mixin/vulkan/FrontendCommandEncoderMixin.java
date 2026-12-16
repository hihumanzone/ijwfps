package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.FrontendEncoderAccess;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes underlying {@link CommandEncoderBackend} on {@link FrontendCommandEncoder} for
 * coalesced buffer-copy barriers.
 */
@Mixin(FrontendCommandEncoder.class)
public abstract class FrontendCommandEncoderMixin implements FrontendEncoderAccess {
    @Shadow
    @Final
    private CommandEncoderBackend backend;

    @Shadow
    private boolean isInRenderPass;

    @Override
    public CommandEncoderBackend ijwfps$backend() {
        return this.backend;
    }

    @Override
    public boolean ijwfps$isInRenderPass() {
        return this.isInRenderPass;
    }
}
