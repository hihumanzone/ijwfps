package com.ijwfps.bridge.entity;

import net.minecraft.client.renderer.entity.EntityRenderer;
import org.jspecify.annotations.Nullable;

/**
 * Epoch-validated direct {@link EntityRenderer} cache bridge on {@code EntityType}, resolving the
 * BadOptimizations + ModernFix lazy {@code EntityRendererMap} clash in {@code O(1)} without
 * Guava {@code LoadingCache.get()} overhead.
 */
public interface EntityTypeRendererCache {
    @Nullable
    EntityRenderer<?, ?> ijwfps$getCachedRenderer(int epoch);

    void ijwfps$setCachedRenderer(int epoch, @Nullable EntityRenderer<?, ?> renderer);
}
