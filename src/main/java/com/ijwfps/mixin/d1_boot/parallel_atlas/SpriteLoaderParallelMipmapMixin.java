package com.ijwfps.mixin.d1_boot.parallel_atlas;

import com.ijwfps.engine.assets.FastAtlasBuilder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Parallelizes {@code SpriteContents.increaseMipLevel} and pre-packs all eligible static atlas
 * sprites across all mip levels on the background reload {@code Executor} inside
 * {@link SpriteLoader#stitch} ({@code V5-RFC-011}).
 */
@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderParallelMipmapMixin {
    @WrapOperation(
            method = "stitch",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> ijwfps$parallelMipmapAndPrepack(
            Runnable runnable,
            Executor executor,
            Operation<CompletableFuture<Void>> original,
            @Local Map<Identifier, TextureAtlasSprite> regions,
            @Local(index = 10) int effectiveMipLevel,
            @Local(index = 14) int atlasWidth,
            @Local(index = 15) int atlasHeight) {
        if (regions != null) {
            CompletableFuture<Void> parallel = FastAtlasBuilder.parallelGenerateMipmapsAndPrepack(
                    regions, atlasWidth, atlasHeight, effectiveMipLevel, executor);
            if (parallel != null) {
                return parallel;
            }
        }
        return original.call(runnable, executor);
    }
}
