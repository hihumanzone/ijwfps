package com.ijwfps.mixin.d1_boot.parallel_atlas;

import com.ijwfps.engine.assets.FastAtlasBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces per-sprite temporary {@code GpuTexture} allocations and {@code ANIMATE_SPRITE_BLIT}
 * draws in {@link TextureAtlas#uploadInitialContents()} with a background-prepacked (or on-demand)
 * contiguous mip staging buffer uploaded once per mip level via
 * {@code CommandEncoder.writeToTexture} ({@code V5-RFC-011}).
 */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasDirectUploadMixin {
    @Shadow
    private List<TextureAtlasSprite> sprites;

    @Shadow
    private TextureResources texture;

    @Shadow
    private int width;

    @Shadow
    private int height;

    @Shadow
    private int maxMipLevel;

    @Shadow
    private int mipLevelCount;

    @Unique
    private @Nullable Map<Identifier, TextureAtlasSprite> ijwfps$pendingRegions;

    @Shadow
    protected abstract void uploadAnimationFrames();

    @Inject(method = "upload", at = @At("HEAD"))
    private void ijwfps$capturePrepackedRegions(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        this.ijwfps$pendingRegions = preparations.regions();
    }

    @Inject(method = "upload", at = @At("RETURN"))
    private void ijwfps$releaseUnconsumedPrepack(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        Map<Identifier, TextureAtlasSprite> pending = this.ijwfps$pendingRegions;
        if (pending != null) {
            this.ijwfps$pendingRegions = null;
            FastAtlasBuilder.discardPrepacked(pending);
        }
    }

    @Inject(method = "uploadInitialContents", at = @At("HEAD"), cancellable = true)
    private void ijwfps$uploadInitialContentsDirect(CallbackInfo ci) {
        Map<Identifier, TextureAtlasSprite> pending = this.ijwfps$pendingRegions;
        this.ijwfps$pendingRegions = null;
        FastAtlasBuilder.PrepackedAtlas prepack = FastAtlasBuilder.takePrepacked(pending);

        if (this.texture == null) {
            if (prepack != null) {
                prepack.free();
            }
            return;
        }
        boolean uploaded;
        if (prepack != null) {
            uploaded = FastAtlasBuilder.tryUploadPrepacked(
                    this.texture.texture(), prepack, this.width, this.height, this.maxMipLevel, this.mipLevelCount);
        } else {
            uploaded = FastAtlasBuilder.tryUploadStaticSpritesDirect(
                    this.texture.texture(),
                    this.sprites,
                    this.width,
                    this.height,
                    this.maxMipLevel,
                    this.mipLevelCount);
        }
        if (uploaded) {
            this.uploadAnimationFrames();
            ci.cancel();
        }
    }
}
