package com.ijwfps.bridge.render;

/**
 * Direct primitive array access for {@code QuadParticleRenderState$Storage}, enabling single-reserve
 * flat batch emission in {@code QuadParticleRenderState.buildLayer}.
 */
public interface QuadParticleStorageAccess {
    float[] ijwfps$floatValues();

    int[] ijwfps$intValues();

    int ijwfps$count();
}
