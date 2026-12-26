package com.ijwfps.mixin.d10_world.lighting_propagation_fast_path;

import com.ijwfps.bridge.server.IjwfpsLightStorageAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hoists {@link DataLayer} and {@link LightChunk} lookups once per popped node on interior
 * ({@code 1..14}) voxels in {@link BlockLightEngine#propagateIncrease} and
 * {@link BlockLightEngine#propagateDecrease}, preserving exact COW {@code copyDataLayer} and
 * section-border {@code sectionsAffectedByLightUpdates} semantics (RFC-028).
 */
@SuppressWarnings("rawtypes")
@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineFastMixin extends LightEngine {
    @Shadow
    @Final
    private BlockPos.MutableBlockPos mutablePos;

    @Shadow
    private int getEmission(long blockPos, BlockState state) {
        throw new AssertionError();
    }

    @SuppressWarnings("unchecked")
    protected BlockLightEngineFastMixin(LightChunkGetter chunkSource, LayerLightSectionStorage storage) {
        super(chunkSource, storage);
    }

    @Inject(method = "propagateIncrease", at = @At("HEAD"), cancellable = true)
    private void ijwfps$propagateIncreaseInterior(long fromPos, long queueEntry, int fromLevel, CallbackInfo ci) {
        int bx = BlockPos.getX(fromPos);
        int by = BlockPos.getY(fromPos);
        int bz = BlockPos.getZ(fromPos);
        int lx = bx & 15;
        int ly = by & 15;
        int lz = bz & 15;
        if (lx == 0 || lx == 15 || ly == 0 || ly == 15 || lz == 0 || lz == 15) {
            return;
        }
        ci.cancel();

        long sectionPos = SectionPos.blockToSection(fromPos);
        IjwfpsLightStorageAccess storageAccess = (IjwfpsLightStorageAccess) this.storage;
        DataLayer layer = storageAccess.ijwfps$getUpdatingLayer(sectionPos);
        if (layer == null) {
            return;
        }

        int maxCandidate = fromLevel - 1;
        boolean writable = false;
        BlockState fromState = null;
        LightChunk chunk = null;
        boolean chunkLoaded = false;

        for (Direction dir : PROPAGATION_DIRECTIONS) {
            if (!LightEngine.QueueEntry.shouldPropagateInDirection(queueEntry, dir)) {
                continue;
            }
            int nlx = lx + dir.getStepX();
            int nly = ly + dir.getStepY();
            int nlz = lz + dir.getStepZ();
            int neighborLevel = layer.get(nlx, nly, nlz);
            if (maxCandidate <= neighborLevel) {
                continue;
            }
            int nx = bx + dir.getStepX();
            int ny = by + dir.getStepY();
            int nz = bz + dir.getStepZ();
            if (!chunkLoaded) {
                chunk = this.getChunk(bx >> 4, bz >> 4);
                chunkLoaded = true;
            }
            this.mutablePos.set(nx, ny, nz);
            BlockState neighborState =
                    chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(this.mutablePos);
            int newLevel = fromLevel - this.getOpacity(neighborState);
            if (newLevel <= neighborLevel) {
                continue;
            }
            if (fromState == null) {
                if (LightEngine.QueueEntry.isFromEmptyShape(queueEntry)) {
                    fromState = Blocks.AIR.defaultBlockState();
                } else {
                    this.mutablePos.set(bx, by, bz);
                    fromState =
                            chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(this.mutablePos);
                }
            }
            if (this.shapeOccludes(fromState, neighborState, dir)) {
                continue;
            }
            if (!writable) {
                layer = storageAccess.ijwfps$getWritableLayer(sectionPos);
                writable = true;
            }
            layer.set(nlx, nly, nlz, newLevel);
            storageAccess.ijwfps$markBlockAffected(sectionPos, nlx, nly, nlz);
            if (newLevel > 1) {
                long neighborPos = BlockPos.asLong(nx, ny, nz);
                this.enqueueIncrease(
                        neighborPos,
                        LightEngine.QueueEntry.increaseSkipOneDirection(
                                newLevel, isEmptyShape(neighborState), dir.getOpposite()));
            }
        }
    }

    @Inject(method = "propagateDecrease", at = @At("HEAD"), cancellable = true)
    private void ijwfps$propagateDecreaseInterior(long fromPos, long queueEntry, CallbackInfo ci) {
        int bx = BlockPos.getX(fromPos);
        int by = BlockPos.getY(fromPos);
        int bz = BlockPos.getZ(fromPos);
        int lx = bx & 15;
        int ly = by & 15;
        int lz = bz & 15;
        if (lx == 0 || lx == 15 || ly == 0 || ly == 15 || lz == 0 || lz == 15) {
            return;
        }
        ci.cancel();

        long sectionPos = SectionPos.blockToSection(fromPos);
        IjwfpsLightStorageAccess storageAccess = (IjwfpsLightStorageAccess) this.storage;
        DataLayer layer = storageAccess.ijwfps$getUpdatingLayer(sectionPos);
        if (layer == null) {
            return;
        }

        int fromLevel = LightEngine.QueueEntry.getFromLevel(queueEntry);
        int decreaseLimit = fromLevel - 1;
        boolean writable = false;
        LightChunk chunk = null;
        boolean chunkLoaded = false;

        for (Direction dir : PROPAGATION_DIRECTIONS) {
            if (!LightEngine.QueueEntry.shouldPropagateInDirection(queueEntry, dir)) {
                continue;
            }
            int nlx = lx + dir.getStepX();
            int nly = ly + dir.getStepY();
            int nlz = lz + dir.getStepZ();
            int neighborLevel = layer.get(nlx, nly, nlz);
            if (neighborLevel == 0) {
                continue;
            }
            int nx = bx + dir.getStepX();
            int ny = by + dir.getStepY();
            int nz = bz + dir.getStepZ();
            long neighborPos = BlockPos.asLong(nx, ny, nz);
            if (neighborLevel <= decreaseLimit) {
                if (!chunkLoaded) {
                    chunk = this.getChunk(bx >> 4, bz >> 4);
                    chunkLoaded = true;
                }
                this.mutablePos.set(nx, ny, nz);
                BlockState neighborState =
                        chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(this.mutablePos);
                int emission = this.getEmission(neighborPos, neighborState);
                if (!writable) {
                    layer = storageAccess.ijwfps$getWritableLayer(sectionPos);
                    writable = true;
                }
                layer.set(nlx, nly, nlz, 0);
                storageAccess.ijwfps$markBlockAffected(sectionPos, nlx, nly, nlz);
                if (emission < neighborLevel) {
                    this.enqueueDecrease(
                            neighborPos,
                            LightEngine.QueueEntry.decreaseSkipOneDirection(neighborLevel, dir.getOpposite()));
                }
                if (emission > 0) {
                    this.enqueueIncrease(
                            neighborPos,
                            LightEngine.QueueEntry.increaseLightFromEmission(emission, isEmptyShape(neighborState)));
                }
            } else {
                this.enqueueIncrease(
                        neighborPos,
                        LightEngine.QueueEntry.increaseOnlyOneDirection(neighborLevel, false, dir.getOpposite()));
            }
        }
    }
}
