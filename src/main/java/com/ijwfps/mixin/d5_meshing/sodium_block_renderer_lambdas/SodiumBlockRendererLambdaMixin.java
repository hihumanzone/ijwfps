package com.ijwfps.mixin.d5_meshing.sodium_block_renderer_lambdas;

import java.util.function.Predicate;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import net.caffeinemc.mods.sodium.client.services.PlatformModelEmitter;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates ~7.14 GiB/Tour (~6.15 GiB/MP) of capturing {@code invokedynamic} lambda allocations
 * in Sodium's {@link BlockRenderer#renderModel} while preserving {@code BetterBlockEntities}'s
 * {@code @Redirect} on {@code PlatformModelEmitter.emitModel}. Backing fields are bound cleanly into
 * {@code renderModel} via {@code IjwfpsMixinPlugin.postApply}.
 */
@Mixin(value = BlockRenderer.class, priority = 1100, remap = false)
public abstract class SodiumBlockRendererLambdaMixin extends AbstractBlockRenderContext {
    @Unique
    private Predicate<Direction> ijwfps$cachedPredicate;

    @Unique
    private PlatformModelEmitter.Bufferer ijwfps$cachedBufferer;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initCachedLambdas(CallbackInfo ci) {
        this.ijwfps$cachedPredicate = this::isFaceCulled;
        this.ijwfps$cachedBufferer = this::bufferDefaultModel;
    }
}
