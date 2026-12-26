package com.ijwfps.mixin.d6_entities.fabric_block_model_fast_path;

import com.ijwfps.bridge.render.VanillaBlockModelAccess;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.util.random.WeightedList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link WeightedVariants}'s entry list for FRAPI pure-vanilla detection. */
@Mixin(WeightedVariants.class)
public abstract class WeightedVariantsAccessMixin implements VanillaBlockModelAccess.WeightedVariantsListAccess {
    @Shadow
    @Final
    private WeightedList<BlockStateModel> list;

    @Override
    public WeightedList<BlockStateModel> ijwfps$weightedList() {
        return this.list;
    }
}
