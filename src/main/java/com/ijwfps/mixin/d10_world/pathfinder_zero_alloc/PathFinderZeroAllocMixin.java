package com.ijwfps.mixin.d10_world.pathfinder_zero_alloc;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.BinaryHeap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.Target;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code targets.stream().collect(Collectors.toMap(...))} with a direct map loop
 * (singleton map fast path for 1-target queries) and replaces {@code O(L²)} {@code list.add(0, n)}
 * in {@link PathFinder#reconstructPath} with {@code O(L)} append + {@link Collections#reverse}
 * (RFC-025).
 */
@Mixin(PathFinder.class)
public abstract class PathFinderZeroAllocMixin {
    @Shadow
    @Final
    private BinaryHeap openSet;

    @Shadow
    @Final
    private NodeEvaluator nodeEvaluator;

    @Shadow
    protected abstract @Nullable Path findPath(
            Node start, Map<Target, BlockPos> targets, float maxRange, int accuracy, float searchDepthMultiplier);

    @Inject(
            method =
                    "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
            at = @At("HEAD"),
            cancellable = true)
    private void ijwfps$findPathNoStream(
            PathNavigationRegion region,
            Mob mob,
            Set<BlockPos> targets,
            float maxRange,
            int accuracy,
            float searchDepthMultiplier,
            CallbackInfoReturnable<@Nullable Path> cir) {
        this.openSet.clear();
        this.nodeEvaluator.prepare(region, mob);
        Node start = this.nodeEvaluator.getStart();
        if (start == null) {
            cir.setReturnValue(null);
            return;
        }
        Map<Target, BlockPos> targetMap;
        int size = targets.size();
        if (size == 0) {
            targetMap = Collections.emptyMap();
        } else if (size == 1) {
            BlockPos pos = targets.iterator().next();
            targetMap = Collections.singletonMap(this.nodeEvaluator.getTarget(pos.getX(), pos.getY(), pos.getZ()), pos);
        } else {
            Object2ObjectOpenHashMap<Target, BlockPos> map = new Object2ObjectOpenHashMap<>(size);
            for (BlockPos pos : targets) {
                map.put(this.nodeEvaluator.getTarget(pos.getX(), pos.getY(), pos.getZ()), pos);
            }
            targetMap = map;
        }
        Path path = this.findPath(start, targetMap, maxRange, accuracy, searchDepthMultiplier);
        this.nodeEvaluator.done();
        cir.setReturnValue(path);
    }

    @Inject(method = "reconstructPath", at = @At("HEAD"), cancellable = true)
    private void ijwfps$reconstructPathLinear(
            Node target, BlockPos targetPos, boolean reached, CallbackInfoReturnable<Path> cir) {
        List<Node> nodes = new ArrayList<>();
        Node current = target;
        nodes.add(current);
        while (current.cameFrom != null) {
            current = current.cameFrom;
            nodes.add(current);
        }
        Collections.reverse(nodes);
        cir.setReturnValue(new Path(nodes, targetPos, reached));
    }
}
