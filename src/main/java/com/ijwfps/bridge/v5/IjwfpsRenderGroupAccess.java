package com.ijwfps.bridge.v5;

/**
 * Exposes {@code RenderTypeFeatureRenderer$Group.canReorder} so {@code V5-RFC-007} ONLY
 * un-interleaves glowing text passes when the active group already reorders/merges draws by
 * {@code RenderType} (preserving 100% Class-B draw-stream parity in both Vanilla and
 * ImmediatelyFast).
 */
public interface IjwfpsRenderGroupAccess {
    boolean ijwfps$canReorder();
}
