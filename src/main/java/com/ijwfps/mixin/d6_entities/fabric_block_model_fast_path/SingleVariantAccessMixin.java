package com.ijwfps.mixin.d6_entities.fabric_block_model_fast_path;

import com.ijwfps.bridge.render.VanillaBlockModelAccess;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link SingleVariant}'s wrapped part for FRAPI pure-vanilla detection. */
@Mixin(SingleVariant.class)
public abstract class SingleVariantAccessMixin implements VanillaBlockModelAccess.SingleVariantPartAccess {
    @Shadow
    @Final
    private BlockStateModelPart model;

    @Override
    public BlockStateModelPart ijwfps$part() {
        return this.model;
    }
}
