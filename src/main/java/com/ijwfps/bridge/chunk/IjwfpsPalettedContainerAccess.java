package com.ijwfps.bridge.chunk;

import net.minecraft.world.level.chunk.Strategy;
import org.jspecify.annotations.Nullable;

/**
 * Internal fast-path duck interface mixed onto {@code PalettedContainer} and uniform snapshots.
 */
public interface IjwfpsPalettedContainerAccess<T> {
    /**
     * Returns the sole value stored in this container if it currently uses a uniform single-value
     * representation, or {@code null} otherwise.
     */
    @Nullable
    T ijwfps$tryGetSingleValue();

    /**
     * Returns this container's chunk indexing strategy.
     */
    Strategy<T> ijwfps$strategy();

    /**
     * Unpacks the axis-aligned sub-box {@code [minX..maxX] x [minY..maxY] x [minZ..maxZ]} into
     * {@code values} using sequential X-row indexing.
     */
    void ijwfps$unpackSubBox(T[] values, int minX, int minY, int minZ, int maxX, int maxY, int maxZ);
}
