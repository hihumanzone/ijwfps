package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.SectionTree;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.TraversableForest;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Forwards {@link IjwfpsSodiumTreeRecycleAccess} recycling from Sodium's {@link SectionTree} to
 * its underlying {@code TraversableForest} ({@code V3-C2}).
 */
@Mixin(value = SectionTree.class, remap = false)
public abstract class SectionTreePoolMixin implements IjwfpsSodiumTreeRecycleAccess {
    @Shadow
    @Final
    public TraversableForest<?> tree;

    @Override
    public void ijwfps$recycleTreeArrays() {
        if (this.tree instanceof IjwfpsSodiumTreeRecycleAccess recycleAccess) {
            recycleAccess.ijwfps$recycleTreeArrays();
        }
    }
}
