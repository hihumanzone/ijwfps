package com.ijwfps.bridge.v5;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * Layer-2 bridge on {@code LevelChunkSection} enabling safe in-place loopback snapshot apply
 * without replacing the section object (preserving Lithium {@code SectionData}; {@code V5-RFC-012}).
 */
public interface IjwfpsSectionLoopbackAccess {
    void ijwfps$applyLoopbackSnapshot(
            short nonEmptyBlockCount,
            short fluidCount,
            PalettedContainer.Data<BlockState> statesData,
            PalettedContainerRO<Holder<Biome>> biomes);

    short ijwfps$getNonEmptyBlockCount();

    short ijwfps$getFluidCount();
}
