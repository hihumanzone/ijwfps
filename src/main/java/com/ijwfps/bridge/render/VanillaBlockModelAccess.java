package com.ijwfps.bridge.render;

import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.util.random.WeightedList;

/**
 * Pure read-only inspection bridges for vanilla {@link BlockStateModel} containers, used by
 * {@code PureVanillaBlockModelDetector} to verify zero custom FRAPI model parts before bypassing
 * {@code MutableMeshImpl} allocation.
 */
public final class VanillaBlockModelAccess {
    private VanillaBlockModelAccess() {}

    public interface SingleVariantPartAccess {
        BlockStateModelPart ijwfps$part();
    }

    public interface WeightedVariantsListAccess {
        WeightedList<BlockStateModel> ijwfps$weightedList();
    }

    public interface MultiPartModelAccess {
        List<BlockStateModel> ijwfps$selectedModels();
    }
}
