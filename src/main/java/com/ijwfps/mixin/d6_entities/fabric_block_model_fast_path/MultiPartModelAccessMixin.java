package com.ijwfps.mixin.d6_entities.fabric_block_model_fast_path;

import com.ijwfps.bridge.render.VanillaBlockModelAccess;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.multipart.MultiPartModel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Read-only bridge exposing {@link MultiPartModel}'s selected sub-models for FRAPI detection. */
@Mixin(MultiPartModel.class)
public abstract class MultiPartModelAccessMixin implements VanillaBlockModelAccess.MultiPartModelAccess {
    @Shadow
    @Final
    private MultiPartModel.SharedBakedState shared;

    @Shadow
    @Final
    private BlockState blockState;

    @Shadow
    private List<BlockStateModel> models;

    @Override
    public List<BlockStateModel> ijwfps$selectedModels() {
        List<BlockStateModel> cached = this.models;
        if (cached == null) {
            if (this.shared == null || this.blockState == null) {
                return null;
            }
            cached = this.shared.selectModels(this.blockState);
            this.models = cached;
        }
        return cached;
    }
}
