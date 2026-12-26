package com.ijwfps.mixin.d6_entities.shared_flags_mirror;

import com.ijwfps.bridge.entity.EntitySharedFlagsAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mirrors {@link Entity#DATA_SHARED_FLAGS_ID} in a primitive {@code byte} field (synchronized on
 * every {@code setSharedFlag}, {@code onSyncedDataUpdated}, and {@code SynchedEntityData} write),
 * avoiding {@code SynchedEntityData.get()} array lookup and {@code Byte} unboxing on hot client and
 * server flag queries.
 */
@Mixin(Entity.class)
public abstract class EntitySharedFlagsMixin implements EntitySharedFlagsAccess {
    @Shadow
    @Final
    private static EntityDataAccessor<Byte> DATA_SHARED_FLAGS_ID;

    @Shadow
    @Final
    private static int FLAG_GLOWING;

    @Shadow
    @Final
    protected SynchedEntityData entityData;

    @Shadow
    private boolean hasGlowingTag;

    @Shadow
    public abstract Level level();

    @Unique
    private byte ijwfps$sharedFlags;

    @Override
    public byte ijwfps$sharedFlags() {
        return this.ijwfps$sharedFlags;
    }

    @Override
    public void ijwfps$setSharedFlagsMirror(byte flags) {
        this.ijwfps$sharedFlags = flags;
    }

    @WrapMethod(method = "getSharedFlag")
    private boolean ijwfps$getSharedFlagFast(int flag, Operation<Boolean> original) {
        return (this.ijwfps$sharedFlags & (1 << flag)) != 0;
    }

    @Inject(method = "setSharedFlag", at = @At("RETURN"))
    private void ijwfps$mirrorSetSharedFlag(int flag, boolean set, CallbackInfo ci) {
        if (set) {
            this.ijwfps$sharedFlags = (byte) (this.ijwfps$sharedFlags | (1 << flag));
        } else {
            this.ijwfps$sharedFlags = (byte) (this.ijwfps$sharedFlags & ~(1 << flag));
        }
    }

    @Inject(method = "onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V", at = @At("HEAD"))
    private void ijwfps$mirrorOnSyncedDataUpdated(EntityDataAccessor<?> key, CallbackInfo ci) {
        if (DATA_SHARED_FLAGS_ID.equals(key)) {
            this.ijwfps$sharedFlags = this.entityData.get(DATA_SHARED_FLAGS_ID);
        }
    }

    @WrapMethod(method = "isCurrentlyGlowing")
    private boolean ijwfps$isCurrentlyGlowingFast(Operation<Boolean> original) {
        return this.level().isClientSide() ? (this.ijwfps$sharedFlags & (1 << FLAG_GLOWING)) != 0 : this.hasGlowingTag;
    }
}
