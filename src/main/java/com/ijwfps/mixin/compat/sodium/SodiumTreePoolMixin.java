package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import com.ijwfps.core.compat.sodium.SodiumTreeArrayPool;
import net.caffeinemc.mods.sodium.client.render.chunk.tree.Tree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces Sodium {@code Tree.<init>} {@code new long[4096]} with {@link SodiumTreeArrayPool#acquire()}
 * (via ASM postApply rewrite) and detaches/returns retired arrays safely ({@code V3-C2}).
 */
@Mixin(value = Tree.class, remap = false)
public abstract class SodiumTreePoolMixin implements IjwfpsSodiumTreeRecycleAccess {
    @Shadow
    @Final
    @Mutable
    protected long[] tree;

    @Override
    public void ijwfps$recycleTreeArrays() {
        long[] arr = this.tree;
        if (arr != null) {
            this.tree = null;
            SodiumTreeArrayPool.release(arr);
        }
    }
}
