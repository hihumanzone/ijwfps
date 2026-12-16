package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.RayOcclusionSectionTree;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.SectionTree;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.Forest;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Recycles both inherited {@link SectionTree#tree} and {@code portalTree} arrays on retired
 * {@link RayOcclusionSectionTree} instances ({@code V3-C2}).
 */
@Mixin(value = RayOcclusionSectionTree.class, remap = false)
public abstract class RayOcclusionSectionTreePoolMixin implements IjwfpsSodiumTreeRecycleAccess {
    @Shadow
    @Final
    private Forest<?> portalTree;

    @Override
    public void ijwfps$recycleTreeArrays() {
        SectionTree self = (SectionTree) (Object) this;
        if (self.tree instanceof IjwfpsSodiumTreeRecycleAccess recycleAccess) {
            recycleAccess.ijwfps$recycleTreeArrays();
        }
        if (this.portalTree instanceof IjwfpsSodiumTreeRecycleAccess portalRecycleAccess) {
            portalRecycleAccess.ijwfps$recycleTreeArrays();
        }
    }
}
