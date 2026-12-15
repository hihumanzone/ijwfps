package com.ijwfps.mixin.world;

import com.ijwfps.core.world.IjwfpsChunkEpochAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Caches deflated collision boxes and stationary single-chunk {@link Level#noCollision} results
 * for resting {@link ItemEntity} instances, invalidating immediately on any bounding-box change,
 * level/chunk change, per-chunk {@code setBlockState} mutation, world-border violation, or
 * intersecting entity collider (boats/shulkers).
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityStationaryCollisionMixin extends Entity {
    @Unique
    private @Nullable AABB ijwfps$lastSourceBox;

    @Unique
    private @Nullable AABB ijwfps$cachedDeflatedBox;

    @Unique
    private @Nullable Level ijwfps$lastColLevel;

    @Unique
    private long ijwfps$lastChunkKey;

    @Unique
    private long ijwfps$lastChunkEpoch;

    @Unique
    private boolean ijwfps$lastNoCollisionTrue;

    protected ItemEntityStationaryCollisionMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/AABB;deflate(D)Lnet/minecraft/world/phys/AABB;"))
    private AABB ijwfps$cacheDeflatedBox(AABB source, double amount, Operation<AABB> original) {
        if (source == this.ijwfps$lastSourceBox && this.ijwfps$cachedDeflatedBox != null) {
            return this.ijwfps$cachedDeflatedBox;
        }
        AABB deflated = original.call(source, amount);
        this.ijwfps$lastSourceBox = source;
        this.ijwfps$cachedDeflatedBox = deflated;
        this.ijwfps$lastNoCollisionTrue = false;
        return deflated;
    }

    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target =
                            "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean ijwfps$cachedStationaryNoCollision(
            Level level, Entity entity, AABB deflatedBox, Operation<Boolean> original) {
        if (this.ijwfps$lastNoCollisionTrue
                && !this.noPhysics
                && this.ijwfps$lastSourceBox == this.getBoundingBox()
                && this.ijwfps$lastColLevel == level) {
            int cx = Mth.floor(deflatedBox.minX) >> 4;
            int cz = Mth.floor(deflatedBox.minZ) >> 4;
            if ((Mth.floor(deflatedBox.maxX) >> 4) == cx && (Mth.floor(deflatedBox.maxZ) >> 4) == cz) {
                long chunkKey = ChunkPos.pack(cx, cz);
                if (chunkKey == this.ijwfps$lastChunkKey) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk instanceof IjwfpsChunkEpochAccess epochAccess
                            && epochAccess.ijwfps$blockStateEpoch() == this.ijwfps$lastChunkEpoch
                            && level.getWorldBorder().isWithinBounds(deflatedBox)
                            && level.getEntityCollisions(entity, deflatedBox).isEmpty()) {
                        return true;
                    }
                }
            }
        }

        boolean noCollision = original.call(level, entity, deflatedBox);
        if (noCollision) {
            int cx = Mth.floor(deflatedBox.minX) >> 4;
            int cz = Mth.floor(deflatedBox.minZ) >> 4;
            if ((Mth.floor(deflatedBox.maxX) >> 4) == cx && (Mth.floor(deflatedBox.maxZ) >> 4) == cz) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk instanceof IjwfpsChunkEpochAccess epochAccess) {
                    this.ijwfps$lastColLevel = level;
                    this.ijwfps$lastChunkKey = ChunkPos.pack(cx, cz);
                    this.ijwfps$lastChunkEpoch = epochAccess.ijwfps$blockStateEpoch();
                    this.ijwfps$lastNoCollisionTrue = true;
                    return true;
                }
            }
        }
        this.ijwfps$lastNoCollisionTrue = false;
        return noCollision;
    }
}
