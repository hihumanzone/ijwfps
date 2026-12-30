package com.ijwfps.bridge.v5;

import net.minecraft.client.model.geom.ModelPart;

/**
 * Bridge mixed onto {@link ModelPart} storing its static GPU atlas slice and cached child array
 * for {@code V5-RFC-015} ({@code render.entity_gpu_part_instancing}).
 */
public interface IjwfpsInstancedPartAccess {
    /** Atlas epoch when the cached slice was uploaded; {@code -1} marks an ineligible custom part. */
    int ijwfps$getInstancedEpoch();

    /** Base vertex index inside {@code StaticPartMeshAtlas}. */
    int ijwfps$getInstancedBaseVertex();

    /** Number of quads belonging to this {@code ModelPart} ({@code 4 * quadCount} vertices). */
    int ijwfps$getInstancedQuadCount();

    /** Records the uploaded static slice (or {@code quadCount = -1} if ineligible). */
    void ijwfps$setInstancedSlice(int baseVertex, int quadCount, int epoch);

    /** Returns a cached flat array of child {@link ModelPart}s (independent of {@code V5-RFC-013}). */
    ModelPart[] ijwfps$getInstancedChildrenArray();
}
