package com.ijwfps.mixin.render;

import com.ijwfps.core.render.FrameGraphScratchPool;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import java.util.BitSet;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Reuses per-frame graph scheduling structures in {@link FrameGraphBuilder#execute} via
 * {@link FrameGraphScratchPool} and replaces {@code ArrayList.iterator()} loops with indexed loops
 * ({@code V3-B7}).
 */
@Mixin(FrameGraphBuilder.class)
public abstract class FrameGraphBuilderFastMixin {
    @Shadow
    @Final
    private List<FrameGraphBuilder.InternalVirtualResource<?>> internalResources;

    @Shadow
    @Final
    private List<FrameGraphBuilder.ExternalResource<?>> externalResources;

    @Shadow
    @Final
    private List<FrameGraphBuilder.Pass> passes;

    @Shadow
    protected abstract BitSet identifyPassesToKeep();

    @Shadow
    protected abstract void discoverAllRequiredPasses(
        FrameGraphBuilder.Pass pass,
        BitSet passesToKeep,
        Deque<FrameGraphBuilder.Pass> queue
    );

    @Shadow
    protected abstract void resolvePassOrder(
        FrameGraphBuilder.Pass pass,
        BitSet passesToKeep,
        BitSet visiting,
        List<FrameGraphBuilder.Pass> passesInOrder
    );

    @Shadow
    protected abstract void assignResourceLifetimes(Collection<FrameGraphBuilder.Pass> passesInOrder);

    /**
     * @author IJWFPS
     * @reason Pools BitSets, queue, ordered list, and lifetime array across frames cleanly (V3-B7).
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    public void execute(GraphicsResourceAllocator allocator, FrameGraphBuilder.Inspector inspector) {
        FrameGraphScratchPool.ScratchFrame scratch = FrameGraphScratchPool.tryAcquire();
        if (scratch == null) {
            this.ijwfps$executeUnpooled(allocator, inspector);
            return;
        }
        try {
            Deque<FrameGraphBuilder.Pass> queue = (Deque<FrameGraphBuilder.Pass>) (Deque<?>) scratch.queue;
            BitSet passesToKeep = scratch.passesToKeep;
            List<FrameGraphBuilder.ExternalResource<?>> externals = this.externalResources;
            for (int i = 0, n = externals.size(); i < n; i++) {
                FrameGraphBuilder.VirtualResource<?> res = externals.get(i);
                FrameGraphBuilder.Pass creator = res.handle.createdBy;
                if (creator != null) {
                    this.discoverAllRequiredPasses(creator, passesToKeep, queue);
                }
            }
            List<FrameGraphBuilder.Pass> allPasses = this.passes;
            int passCount = allPasses.size();
            for (int i = 0; i < passCount; i++) {
                FrameGraphBuilder.Pass pass = allPasses.get(i);
                if (pass.disableCulling) {
                    this.discoverAllRequiredPasses(pass, passesToKeep, queue);
                }
            }

            List<FrameGraphBuilder.Pass> passesInOrder =
                (List<FrameGraphBuilder.Pass>) (List<?>) scratch.passesInOrder;
            BitSet visiting = scratch.visiting;
            for (int i = 0; i < passCount; i++) {
                this.resolvePassOrder(allPasses.get(i), passesToKeep, visiting, passesInOrder);
            }

            this.ijwfps$assignResourceLifetimesPooled(passesInOrder, scratch);

            List<FrameGraphBuilder.InternalVirtualResource<?>> internals = this.internalResources;
            int orderedCount = passesInOrder.size();
            for (int i = 0; i < orderedCount; i++) {
                FrameGraphBuilder.Pass pass = passesInOrder.get(i);
                List<FrameGraphBuilder.InternalVirtualResource<?>> acquireList = pass.resourcesToAcquire;
                for (int j = 0, ac = acquireList.size(); j < ac; j++) {
                    FrameGraphBuilder.InternalVirtualResource<?> res = acquireList.get(j);
                    inspector.acquireResource(res.name);
                    res.acquire(allocator);
                }

                inspector.beforeExecutePass(pass.name);
                pass.task.run();
                inspector.afterExecutePass(pass.name);

                BitSet releaseBits = pass.resourcesToRelease;
                for (int resId = releaseBits.nextSetBit(0); resId >= 0; resId = releaseBits.nextSetBit(resId + 1)) {
                    FrameGraphBuilder.InternalVirtualResource<?> res = internals.get(resId);
                    inspector.releaseResource(res.name);
                    res.release(allocator);
                }
            }
        } finally {
            scratch.release(this.internalResources.size());
        }
    }

    @Unique
    private void ijwfps$assignResourceLifetimesPooled(
        List<FrameGraphBuilder.Pass> passesInOrder,
        FrameGraphScratchPool.ScratchFrame scratch
    ) {
        List<FrameGraphBuilder.InternalVirtualResource<?>> internals = this.internalResources;
        Object[] lastPassByResource = scratch.ensureLastPassCapacity(internals.size());
        for (int i = 0, n = passesInOrder.size(); i < n; i++) {
            FrameGraphBuilder.Pass pass = passesInOrder.get(i);
            BitSet reqIds = pass.requiredResourceIds;
            for (int resId = reqIds.nextSetBit(0); resId >= 0; resId = reqIds.nextSetBit(resId + 1)) {
                FrameGraphBuilder.InternalVirtualResource<?> res = internals.get(resId);
                FrameGraphBuilder.Pass prev = (FrameGraphBuilder.Pass) lastPassByResource[resId];
                lastPassByResource[resId] = pass;
                if (prev == null) {
                    pass.resourcesToAcquire.add(res);
                } else {
                    prev.resourcesToRelease.clear(resId);
                }
                pass.resourcesToRelease.set(resId);
            }
        }
    }

    @Unique
    private void ijwfps$executeUnpooled(
        GraphicsResourceAllocator allocator,
        FrameGraphBuilder.Inspector inspector
    ) {
        BitSet passesToKeep = this.identifyPassesToKeep();
        List<FrameGraphBuilder.Pass> passesInOrder = new java.util.ArrayList<>(passesToKeep.cardinality());
        BitSet visiting = new BitSet(this.passes.size());
        for (int i = 0, n = this.passes.size(); i < n; i++) {
            this.resolvePassOrder(this.passes.get(i), passesToKeep, visiting, passesInOrder);
        }
        this.assignResourceLifetimes(passesInOrder);
        List<FrameGraphBuilder.InternalVirtualResource<?>> internals = this.internalResources;
        for (int i = 0, n = passesInOrder.size(); i < n; i++) {
            FrameGraphBuilder.Pass pass = passesInOrder.get(i);
            for (int j = 0, ac = pass.resourcesToAcquire.size(); j < ac; j++) {
                FrameGraphBuilder.InternalVirtualResource<?> res = pass.resourcesToAcquire.get(j);
                inspector.acquireResource(res.name);
                res.acquire(allocator);
            }
            inspector.beforeExecutePass(pass.name);
            pass.task.run();
            inspector.afterExecutePass(pass.name);
            for (int resId = pass.resourcesToRelease.nextSetBit(0);
                resId >= 0;
                resId = pass.resourcesToRelease.nextSetBit(resId + 1)) {
                FrameGraphBuilder.InternalVirtualResource<?> res = internals.get(resId);
                inspector.releaseResource(res.name);
                res.release(allocator);
            }
        }
    }
}
