package com.ijwfps.mixin.d5_meshing.sodium_directional_visgraph;

import com.ijwfps.bridge.chunk.IjwfpsBitArrayWordsAccess;
import com.ijwfps.core.chunk.DirectionalVisGraphSolver;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.DirectionalVisGraph;
import net.caffeinemc.mods.sodium.client.util.collections.BitArray;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces Sodium's allocating {@link DirectionalVisGraph#resolveWithDirections} with the
 * worker-local scratch, early-exit {@link DirectionalVisGraphSolver} (RFC-020).
 */
@Mixin(value = DirectionalVisGraph.class, remap = false)
public abstract class SodiumDirectionalVisGraphFastMixin {
    @Shadow
    @Final
    private BitArray blocks;

    /**
     * @author IJWFPS
     * @reason Zero-alloc ThreadLocal scratch + early-exit face loop + single bitmask write per startDir.
     */
    @Overwrite
    private VisibilitySet resolveWithDirections(int allowedDirs) {
        return DirectionalVisGraphSolver.resolveWithDirections(
                ((IjwfpsBitArrayWordsAccess) this.blocks).ijwfps$words(), allowedDirs);
    }
}
