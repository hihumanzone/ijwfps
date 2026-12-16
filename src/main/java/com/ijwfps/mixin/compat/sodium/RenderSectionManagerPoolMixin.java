package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.compat.sodium.IjwfpsSodiumTreeRecycleAccess;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import java.util.Map;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.CullType;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.SectionTree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks evicted {@code SectionTree} instances leaving {@code RenderSectionManager.cullResults}
 * and returns their {@code long[4096]} arrays only after {@code renderTree} no longer references
 * them ({@code V3-C2}).
 */
@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class RenderSectionManagerPoolMixin {
    @Shadow
    private SectionTree renderTree;

    @Shadow
    @Final
    private Map<CullType, SectionTree> cullResults;

    @Unique
    private final ReferenceArrayList<SectionTree> ijwfps$pendingRetiredTrees = new ReferenceArrayList<>();

    @Unique
    private void ijwfps$queueRetiredTree(Object oldObj, Object newObj) {
        if (oldObj instanceof SectionTree oldTree && oldObj != newObj) {
            if (!this.ijwfps$pendingRetiredTrees.contains(oldTree)) {
                this.ijwfps$pendingRetiredTrees.add(oldTree);
            }
        }
    }

    @SuppressWarnings("rawtypes")
    @Redirect(
            method = "prepareRenderTrees",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object ijwfps$captureRemovedLocalTree(Map map, Object key) {
        Object removed = map.remove(key);
        this.ijwfps$queueRetiredTree(removed, null);
        return removed;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(
            method = "consumeCullTaskResults",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object ijwfps$captureReplacedCullTree(Map map, Object key, Object value) {
        Object prev = map.put(key, value);
        this.ijwfps$queueRetiredTree(prev, value);
        return prev;
    }

    @Inject(method = "prepareRenderTrees", at = @At("RETURN"))
    private void ijwfps$recycleRetiredCullTrees(CallbackInfo ci) {
        for (int i = this.ijwfps$pendingRetiredTrees.size() - 1; i >= 0; i--) {
            SectionTree candidate = this.ijwfps$pendingRetiredTrees.get(i);
            if (candidate != this.renderTree && !this.cullResults.containsValue(candidate)) {
                this.ijwfps$pendingRetiredTrees.remove(i);
                if (candidate instanceof IjwfpsSodiumTreeRecycleAccess recycleAccess) {
                    recycleAccess.ijwfps$recycleTreeArrays();
                }
            }
        }
    }

    @Inject(method = "destroy", at = @At("RETURN"))
    private void ijwfps$recycleAllOnDestroy(CallbackInfo ci) {
        if (this.renderTree instanceof IjwfpsSodiumTreeRecycleAccess renderRecycle) {
            renderRecycle.ijwfps$recycleTreeArrays();
        }
        for (SectionTree tree : this.cullResults.values()) {
            if (tree instanceof IjwfpsSodiumTreeRecycleAccess recycleAccess) {
                recycleAccess.ijwfps$recycleTreeArrays();
            }
        }
        for (int i = 0; i < this.ijwfps$pendingRetiredTrees.size(); i++) {
            if (this.ijwfps$pendingRetiredTrees.get(i) instanceof IjwfpsSodiumTreeRecycleAccess recycleAccess) {
                recycleAccess.ijwfps$recycleTreeArrays();
            }
        }
        this.ijwfps$pendingRetiredTrees.clear();
    }
}
