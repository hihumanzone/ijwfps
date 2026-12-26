package com.ijwfps.mixin.d6_entities.particle_air_collision;

import com.ijwfps.core.render.ParticleAirCollision;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds a sound, zero-allocation air/empty-section fast path and lazy {@link AABB} materialization
 * to {@link Particle#move(double, double, double)}, eliminating vanilla {@code BlockCollisions},
 * {@code Vec3}, {@code Shapes.create}, and {@code AABB.move} allocations on open-air particle ticks
 * while falling back verbatim to vanilla {@code Entity.collideBoundingBox} whenever any non-empty
 * block collider is nearby.
 */
@Mixin(Particle.class)
public abstract class ParticleAirCollisionMixin {
    @Shadow
    @Final
    private static double MAXIMUM_COLLISION_VELOCITY_SQUARED;

    @Shadow
    @Final
    protected ClientLevel level;

    @Shadow
    protected double x;

    @Shadow
    protected double y;

    @Shadow
    protected double z;

    @Shadow
    protected double xd;

    @Shadow
    protected double yd;

    @Shadow
    protected double zd;

    @Shadow
    private AABB bb;

    @Shadow
    protected boolean onGround;

    @Shadow
    protected boolean hasPhysics;

    @Shadow
    private boolean stoppedByCollision;

    @Unique
    private double ijwfps$minX;

    @Unique
    private double ijwfps$minY;

    @Unique
    private double ijwfps$minZ;

    @Unique
    private double ijwfps$maxX;

    @Unique
    private double ijwfps$maxY;

    @Unique
    private double ijwfps$maxZ;

    @Unique
    private boolean ijwfps$bbDirty;

    @Unique
    private boolean ijwfps$bbTracked;

    @Inject(method = "setBoundingBox", at = @At("HEAD"))
    private void ijwfps$onSetBoundingBox(AABB bb, CallbackInfo ci) {
        this.ijwfps$minX = bb.minX;
        this.ijwfps$minY = bb.minY;
        this.ijwfps$minZ = bb.minZ;
        this.ijwfps$maxX = bb.maxX;
        this.ijwfps$maxY = bb.maxY;
        this.ijwfps$maxZ = bb.maxZ;
        this.ijwfps$bbDirty = false;
        this.ijwfps$bbTracked = true;
    }

    @Inject(method = "getBoundingBox", at = @At("HEAD"))
    private void ijwfps$materializeBeforeGetBoundingBox(CallbackInfoReturnable<AABB> cir) {
        if (this.ijwfps$bbDirty) {
            this.bb = new AABB(
                    this.ijwfps$minX,
                    this.ijwfps$minY,
                    this.ijwfps$minZ,
                    this.ijwfps$maxX,
                    this.ijwfps$maxY,
                    this.ijwfps$maxZ);
            this.ijwfps$bbDirty = false;
        }
    }

    @WrapMethod(method = "move")
    private void ijwfps$fastAirMove(double xa, double ya, double za, Operation<Void> original) {
        if (this.stoppedByCollision) {
            return;
        }
        if (!this.ijwfps$bbTracked || !ParticleAirCollision.usesStandardBoundingBox(((Object) this).getClass())) {
            original.call(xa, ya, za);
            return;
        }

        boolean moving = xa != 0.0 || ya != 0.0 || za != 0.0;
        if (!moving) {
            this.onGround = false;
            return;
        }

        if (this.hasPhysics && xa * xa + ya * ya + za * za < MAXIMUM_COLLISION_VELOCITY_SQUARED) {
            if (!ParticleAirCollision.hasNoBlockCollisions(
                    this.level,
                    this.ijwfps$minX,
                    this.ijwfps$minY,
                    this.ijwfps$minZ,
                    this.ijwfps$maxX,
                    this.ijwfps$maxY,
                    this.ijwfps$maxZ,
                    xa,
                    ya,
                    za)) {
                // Non-empty collider nearby: delegate verbatim to vanilla move() (getBoundingBox()
                // materializes this.bb automatically if dirty).
                original.call(xa, ya, za);
                return;
            }
        }

        // Exact vanilla post-collision update when movement is unimpeded (xa/ya/za unchanged).
        double newMinX = this.ijwfps$minX + xa;
        double newMinY = this.ijwfps$minY + ya;
        double newMinZ = this.ijwfps$minZ + za;
        double newMaxX = this.ijwfps$maxX + xa;
        double newMaxY = this.ijwfps$maxY + ya;
        double newMaxZ = this.ijwfps$maxZ + za;
        this.ijwfps$minX = newMinX;
        this.ijwfps$minY = newMinY;
        this.ijwfps$minZ = newMinZ;
        this.ijwfps$maxX = newMaxX;
        this.ijwfps$maxY = newMaxY;
        this.ijwfps$maxZ = newMaxZ;
        this.ijwfps$bbDirty = true;

        this.x = (newMinX + newMaxX) * 0.5;
        this.y = newMinY;
        this.z = (newMinZ + newMaxZ) * 0.5;
        this.onGround = false;
    }
}
