package com.ijwfps.bridge.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3x2fc;

/**
 * Marker/fast-path bridge for {@code TextRenderable} implementations that read their pose
 * synchronously without retaining the matrix reference (specifically {@code BakedSheetGlyph}
 * glyph and effect instances), enabling zero-allocation 2D GUI rendering.
 */
public interface SafePoseRenderable {
    void ijwfps$render2d(Matrix3x2fc pose, VertexConsumer buffer, int packedLightCoords, boolean flat);
}
