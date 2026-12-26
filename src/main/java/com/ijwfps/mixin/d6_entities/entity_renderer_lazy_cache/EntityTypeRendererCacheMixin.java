package com.ijwfps.mixin.d6_entities.entity_renderer_lazy_cache;

import com.ijwfps.bridge.entity.EntityTypeRendererCache;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds a single epoch-validated {@link EntityRenderer} cache slot on {@link EntityType} so lazy
 * renderer maps (such as ModernFix's {@code EntityRendererMap}) are populated on first access and
 * cleanly cleared on resource reloads.
 */
@Mixin(EntityType.class)
public abstract class EntityTypeRendererCacheMixin implements EntityTypeRendererCache {
    @Unique
    private @Nullable EntityRenderer<?, ?> ijwfps$cachedRenderer;

    @Unique
    private int ijwfps$cachedEpoch;

    @Override
    public @Nullable EntityRenderer<?, ?> ijwfps$getCachedRenderer(int epoch) {
        return this.ijwfps$cachedEpoch == epoch ? this.ijwfps$cachedRenderer : null;
    }

    @Override
    public void ijwfps$setCachedRenderer(int epoch, @Nullable EntityRenderer<?, ?> renderer) {
        this.ijwfps$cachedRenderer = renderer;
        this.ijwfps$cachedEpoch = epoch;
    }
}
