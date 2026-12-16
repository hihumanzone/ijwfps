package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.BaseBiForest;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.Tree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Recycles {@code mainTree} and {@code secondaryTree} arrays inside Sodium {@link BaseBiForest}
 * instances once dead ({@code V3-C2}).
 */
@Mixin(value = BaseBiForest.class, remap = false)
public abstract class BaseBiForestPoolMixin implements IjwfpsSodiumTreeRecycleAccess {
    @Shadow
    @Final
    protected Tree mainTree;

    @Shadow
    protected Tree secondaryTree;

    @Override
    public void ijwfps$recycleTreeArrays() {
        if (this.mainTree != null) {
            ((IjwfpsSodiumTreeRecycleAccess) this.mainTree).ijwfps$recycleTreeArrays();
        }
        if (this.secondaryTree != null) {
            ((IjwfpsSodiumTreeRecycleAccess) this.secondaryTree).ijwfps$recycleTreeArrays();
        }
    }
}
