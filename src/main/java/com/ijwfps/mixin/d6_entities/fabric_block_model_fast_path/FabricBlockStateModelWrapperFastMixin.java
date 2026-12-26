package com.ijwfps.mixin.d6_entities.fabric_block_model_fast_path;

import com.ijwfps.core.render.PureVanillaBlockModelDetector;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.block.model.BlockStateModelWrapper;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Restores vanilla {@link BlockModelRenderState#setupModel} for pure-vanilla {@link BlockStateModel}
 * wrappers when {@code fabric-renderer-api-v1} is installed, eliminating ~1.79 GiB/trial of
 * {@code MutableMeshImpl} + {@code immutableCopy()} allocations on item frames, block displays, and
 * minecarts while routing those models through Sodium's fast {@code BakedModelEncoder} path.
 *
 * <p>Any custom FRAPI {@code BlockStateModel}, custom {@code BlockStateModelPart}, or
 * {@code MeshQuadCollection} delegates verbatim to FRAPI's {@code setupMesh}/{@code emitQuads}.
 */
@Mixin(value = BlockStateModelWrapper.class, priority = 1100)
public abstract class FabricBlockStateModelWrapperFastMixin {
    @Shadow
    @Final
    private BlockStateModel model;

    @Shadow
    @Final
    private Matrix4fc transformation;

    @Shadow
    private void updateTints(BlockModelRenderState output, BlockState state) {}

    @Unique
    private byte ijwfps$pureVanillaState;

    @WrapMethod(method = "update")
    private void ijwfps$updateFastPureVanilla(
            BlockModelRenderState output,
            BlockState state,
            BlockDisplayContext displayContext,
            long seed,
            Operation<Void> original) {
        byte cached = this.ijwfps$pureVanillaState;
        if (cached == 0) {
            cached = PureVanillaBlockModelDetector.isPureVanilla(this.model) ? (byte) 1 : (byte) -1;
            this.ijwfps$pureVanillaState = cached;
        }
        if (cached == 1) {
            List<BlockStateModelPart> parts = output.setupModel(this.transformation, this.model.hasMaterialFlag(1));
            this.model.collectParts(output.scratchRandomSource(seed), parts);
            this.updateTints(output, state);
            return;
        }
        original.call(output, state, displayContext, seed);
    }
}
