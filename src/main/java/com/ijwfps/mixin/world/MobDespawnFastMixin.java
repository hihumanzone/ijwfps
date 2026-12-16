package com.ijwfps.mixin.world;

import java.util.List;
import java.util.RandomAccess;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces {@link Mob#checkDespawn()}'s iterator-allocating {@code getNearestPlayer} scan and
 * duplicate distance calculation with direct single-player and indexed {@link RandomAccess} scans
 * preserving exact vanilla despawn and {@code noActionTime} parity ({@code V3-E5}).
 */
@Mixin(Mob.class)
public abstract class MobDespawnFastMixin extends LivingEntity {
    protected MobDespawnFastMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Shadow
    public abstract boolean isPersistenceRequired();

    @Shadow
    public abstract boolean requiresCustomPersistence();

    @Shadow
    public abstract boolean removeWhenFarAway(double distanceSqr);

    /**
     * @author IJWFPS
     * @reason Single-player fast path and indexed player scan without iterator or duplicate distanceToSqr (V3-E5).
     */
    @Overwrite
    public void checkDespawn() {
        Level level = this.level();
        if (level.getDifficulty() == Difficulty.PEACEFUL && !this.getType().isAllowedInPeaceful()) {
            this.discard();
            return;
        }

        boolean persistent = this.isPersistenceRequired() || this.requiresCustomPersistence();
        List<? extends Player> players = level.players();
        int playerCount = players.size();
        Player nearest = null;
        double distSqr = -1.0;

        if (playerCount == 1) {
            Player player = players.get(0);
            if (!player.isSpectator()) {
                nearest = player;
                distSqr = player.distanceToSqr(this);
            }
        } else if (playerCount > 1) {
            if (players instanceof RandomAccess) {
                for (int i = 0; i < playerCount; i++) {
                    Player player = players.get(i);
                    if (!player.isSpectator()) {
                        double candidate = player.distanceToSqr(this);
                        if (distSqr < 0.0 || candidate < distSqr) {
                            distSqr = candidate;
                            nearest = player;
                        }
                    }
                }
            } else {
                nearest = level.getNearestPlayer(this, -1.0);
                if (nearest != null) {
                    distSqr = nearest.distanceToSqr(this);
                }
            }
        }

        if (nearest != null) {
            var category = this.getType().getCategory();
            int despawnDist = category.getDespawnDistance();
            double despawnDistSqr = (double) despawnDist * despawnDist;
            if (!persistent && distSqr > despawnDistSqr && this.removeWhenFarAway(distSqr)) {
                this.discard();
            }

            int noDespawnDist = category.getNoDespawnDistance();
            double noDespawnDistSqr = (double) noDespawnDist * noDespawnDist;
            if (!persistent
                && this.noActionTime > 600
                && this.random.nextInt(800) == 0
                && distSqr > noDespawnDistSqr
                && this.removeWhenFarAway(distSqr)) {
                this.discard();
            } else if (distSqr < noDespawnDistSqr) {
                this.noActionTime = 0;
            }
        }
    }
}
