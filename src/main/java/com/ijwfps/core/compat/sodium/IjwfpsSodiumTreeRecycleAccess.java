package com.ijwfps.core.compat.sodium;

/**
 * Mixin bridge on Sodium's {@code Tree}, {@code BaseBiForest}/{@code BaseMultiForest}, and
 * {@code SectionTree}/{@code RayOcclusionSectionTree} to return retired {@code long[4096]} arrays
 * to {@link SodiumTreeArrayPool} ({@code V3-C2}).
 */
public interface IjwfpsSodiumTreeRecycleAccess {
    void ijwfps$recycleTreeArrays();
}
