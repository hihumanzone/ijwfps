package com.ijwfps.mixin.d6_entities.entity_renderer_lazy_cache;

import com.ijwfps.bridge.entity.EntityTypeRendererCache;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lazily caches resolved {@link EntityRenderer} references directly on {@link EntityType} on first
 * lookup and invalidates/clears all cached references on {@link #onResourceManagerReload}.
 *
 * <p>Resolves the BadOptimizations ({@code priority=700}) + ModernFix lazy {@code EntityRendererMap}
 * clash without modifying either mod, skipping skin-dispatched avatar types
 * ({@link AbstractClientPlayer}, {@link ClientMannequin}, {@link AvatarRenderState}).
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 1100)
public abstract class EntityRenderDispatcherLazyCacheMixin {
    @Unique
    private static final AtomicInteger IJWFPS_EPOCH_COUNTER = new AtomicInteger(1);

    @Unique
    private int ijwfps$cacheEpoch = IJWFPS_EPOCH_COUNTER.getAndIncrement();

    @Unique
    private final ArrayList<EntityTypeRendererCache> ijwfps$cachedTypes = new ArrayList<>(64);

    @SuppressWarnings("unchecked")
    @WrapMethod(
            method =
                    "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;")
    private <T extends Entity> EntityRenderer<? super T, ?> ijwfps$getRendererCachedEntity(
            T entity, Operation<EntityRenderer<? super T, ?>> original) {
        EntityType<?> type = entity.getType();
        EntityTypeRendererCache cache = (EntityTypeRendererCache) type;
        int epoch = this.ijwfps$cacheEpoch;
        EntityRenderer<?, ?> cached = cache.ijwfps$getCachedRenderer(epoch);
        if (cached != null) {
            return (EntityRenderer<? super T, ?>) cached;
        }
        EntityRenderer<? super T, ?> resolved = original.call(entity);
        if (resolved != null && !(entity instanceof AbstractClientPlayer) && !(entity instanceof ClientMannequin)) {
            this.ijwfps$storeCached(cache, epoch, resolved);
        }
        return resolved;
    }

    @SuppressWarnings("unchecked")
    @WrapMethod(
            method =
                    "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;")
    private <S extends EntityRenderState> EntityRenderer<?, ? super S> ijwfps$getRendererCachedState(
            S state, Operation<EntityRenderer<?, ? super S>> original) {
        EntityType<?> type = state.entityType;
        if (type != null) {
            EntityTypeRendererCache cache = (EntityTypeRendererCache) type;
            int epoch = this.ijwfps$cacheEpoch;
            EntityRenderer<?, ?> cached = cache.ijwfps$getCachedRenderer(epoch);
            if (cached != null) {
                return (EntityRenderer<?, ? super S>) cached;
            }
            EntityRenderer<?, ? super S> resolved = original.call(state);
            if (resolved != null && !(state instanceof AvatarRenderState)) {
                this.ijwfps$storeCached(cache, epoch, resolved);
            }
            return resolved;
        }
        return original.call(state);
    }

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void ijwfps$invalidateRendererCacheOnReload(ResourceManager resourceManager, CallbackInfo ci) {
        this.ijwfps$cacheEpoch = IJWFPS_EPOCH_COUNTER.getAndIncrement();
        ArrayList<EntityTypeRendererCache> list = this.ijwfps$cachedTypes;
        for (int i = 0, n = list.size(); i < n; i++) {
            list.get(i).ijwfps$setCachedRenderer(0, null);
        }
        list.clear();
    }

    @Unique
    private void ijwfps$storeCached(EntityTypeRendererCache cache, int epoch, EntityRenderer<?, ?> renderer) {
        cache.ijwfps$setCachedRenderer(epoch, renderer);
        this.ijwfps$cachedTypes.add(cache);
    }
}
