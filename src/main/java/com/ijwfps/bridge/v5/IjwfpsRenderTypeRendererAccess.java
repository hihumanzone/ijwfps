package com.ijwfps.bridge.v5;

/**
 * Exposes whether {@code RenderTypeFeatureRenderer.currentGroup} allows draw reordering
 * ({@code V5-RFC-007}).
 */
public interface IjwfpsRenderTypeRendererAccess {
    boolean ijwfps$isCurrentGroupReorderable();
}
