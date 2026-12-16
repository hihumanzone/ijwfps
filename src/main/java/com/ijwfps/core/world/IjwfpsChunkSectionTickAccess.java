package com.ijwfps.core.world;

/**
 * Attaches owning {@link IjwfpsLevelChunkTickMaskAccess} and section index onto a {@code LevelChunkSection}.
 */
public interface IjwfpsChunkSectionTickAccess {
    void ijwfps$bindChunkSection(IjwfpsLevelChunkTickMaskAccess chunk, int sectionIndex);
}
