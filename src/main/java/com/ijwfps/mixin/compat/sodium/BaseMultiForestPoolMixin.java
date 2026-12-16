package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.BaseMultiForest;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.Tree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Recycles {@code Tree} backing arrays inside Sodium {@link BaseMultiForest} instances once dead
 * ({@code V3-C2}).
 */
@Mixin(value = BaseMultiForest.class, remap = false)
public abstract class BaseMultiForestPoolMixin implements IjwfpsSodiumTreeRecycleAccess {
    @Shadow
    @Final
    protected Tree[] trees;

    @Override
    public void ijwfps$recycleTreeArrays() {
        if (this.trees != null) {
            for (Tree t : this.trees) {
                if (t != null) {
                    ((IjwfpsSodiumTreeRecycleAccess) t).ijwfps$recycleTreeArrays();
                }
            }
        }
    }
}
