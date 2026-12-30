package com.ijwfps.mixin.d8_network.chunk_loopback;

import com.ijwfps.bridge.v5.IjwfpsSectionLoopbackAccess;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * In-place section snapshot read/write bridge on {@link LevelChunkSection} ({@code V5-RFC-012}).
 */
@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionLoopbackMixin implements IjwfpsSectionLoopbackAccess {
    @Shadow
    private short nonEmptyBlockCount;

    @Shadow
    private short fluidCount;

    @Shadow
    private short tickingBlockCount;

    @Shadow
    private short tickingFluidCount;

    @Shadow
    @Final
    private PalettedContainer<BlockState> states;

    @Shadow
    private PalettedContainerRO<Holder<Biome>> biomes;

    @Override
    public void ijwfps$applyLoopbackSnapshot(
            short nonEmptyBlockCount,
            short fluidCount,
            PalettedContainer.Data<BlockState> statesData,
            PalettedContainerRO<Holder<Biome>> biomes) {
        this.nonEmptyBlockCount = nonEmptyBlockCount;
        this.fluidCount = fluidCount;
        this.tickingBlockCount = 0;
        this.tickingFluidCount = 0;
        this.states.data = statesData;
        this.biomes = biomes;
    }

    @Override
    public short ijwfps$getNonEmptyBlockCount() {
        return this.nonEmptyBlockCount;
    }

    @Override
    public short ijwfps$getFluidCount() {
        return this.fluidCount;
    }
}
