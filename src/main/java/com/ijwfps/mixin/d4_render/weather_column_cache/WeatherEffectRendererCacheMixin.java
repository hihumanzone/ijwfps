package com.ijwfps.mixin.d4_render.weather_column_cache;

import com.ijwfps.bridge.render.WeatherRenderStateFastAccess;
import com.ijwfps.core.render.WeatherColumnCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * L1-cached weather column grid and persistent native vertex buffer for {@link WeatherEffectRenderer}.
 *
 * <p>Preserves full compatibility with {@code MoreCulling} (live {@code rainCulling} frustum test
 * with zero {@code AABB} allocations) and {@code Sodium Extra} (never intercepts {@link #render}
 * at {@code HEAD}, so Sodium Extra's rain/snow detail toggle continues to cancel cleanly).
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererCacheMixin {
    @Shadow
    @Final
    private static Identifier RAIN_LOCATION;

    @Shadow
    @Final
    private static Identifier SNOW_LOCATION;

    @Shadow
    @Final
    private float[] columnSizeX;

    @Shadow
    @Final
    private float[] columnSizeZ;

    @Shadow
    @Final
    private TextureManager textureManager;

    @Shadow
    private @Nullable TextureHandle rainTexture;

    @Shadow
    private @Nullable TextureHandle snowTexture;

    @Shadow
    private @Nullable PrimitiveTopology primitiveTopology;

    @Shadow
    private int indexCount;

    @Shadow
    private void uploadVertexBuffer(ByteBuffer buffer) {}

    @Unique
    private final WeatherColumnCache ijwfps$columnCache = new WeatherColumnCache();

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ijwfps$extractWeatherCached(
            ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState renderState, CallbackInfo ci) {
        if (this.ijwfps$columnCache.extractFast(level, partialTicks, cameraPos, renderState)) {
            ci.cancel();
        }
    }

    @Inject(method = "prepare", at = @At("HEAD"), cancellable = true)
    private void ijwfps$prepareWeatherDirect(Vec3 cameraPos, WeatherRenderState renderState, CallbackInfo ci) {
        if (!(renderState instanceof WeatherRenderStateFastAccess fastState) || !fastState.ijwfps$useFastColumns()) {
            return;
        }
        int totalColumns = fastState.ijwfps$fastRainCount() + fastState.ijwfps$fastSnowCount();
        if (totalColumns == 0) {
            ci.cancel();
            return;
        }
        ByteBuffer buf =
                this.ijwfps$columnCache.buildVerticesDirect(cameraPos, renderState, this.columnSizeX, this.columnSizeZ);
        if (buf == null) {
            return;
        }
        this.uploadVertexBuffer(buf);
        this.primitiveTopology = PrimitiveTopology.QUADS;
        this.indexCount = totalColumns * 6;
        RenderSystem.AutoStorageIndexBuffer autoIndices = RenderSystem.getSequentialBuffer(this.primitiveTopology);
        autoIndices.requestIndexCount(this.indexCount);
        this.rainTexture = this.textureManager.getTexture(RAIN_LOCATION);
        this.snowTexture = this.textureManager.getTexture(SNOW_LOCATION);
        ci.cancel();
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"))
    private int ijwfps$redirectColumnListSize(
            List<WeatherEffectRenderer.ColumnInstance> list,
            WeatherRenderState renderState,
            RenderPass renderPass,
            @Nullable OitStage oitStage) {
        if (renderState instanceof WeatherRenderStateFastAccess fastState && fastState.ijwfps$useFastColumns()) {
            if (list == renderState.rainColumns) {
                return fastState.ijwfps$fastRainCount();
            }
            if (list == renderState.snowColumns) {
                return fastState.ijwfps$fastSnowCount();
            }
        }
        return list.size();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$closeWeatherCache(CallbackInfo ci) {
        this.ijwfps$columnCache.close();
    }
}
