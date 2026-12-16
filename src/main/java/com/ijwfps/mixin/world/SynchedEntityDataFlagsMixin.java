package com.ijwfps.mixin.world;

import com.ijwfps.core.entity.IjwfpsEntityFlagBridge;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Mirrors {@link Entity#DATA_SHARED_FLAGS_ID} updates directly onto {@link IjwfpsEntityFlagBridge}
 * without allocating {@code CallbackInfo}.
 */
@Mixin(SynchedEntityData.class)
public abstract class SynchedEntityDataFlagsMixin {
    @Shadow
    private <T> SynchedEntityData.DataItem<T> getItem(EntityDataAccessor<T> accessor) {
        return null;
    }

    @Redirect(
            method = {"set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V", "assignValues"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/syncher/SyncedDataHolder;onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V"))
    private void ijwfps$mirrorSharedFlags(SyncedDataHolder holder, EntityDataAccessor<?> accessor) {
        if (accessor == Entity.DATA_SHARED_FLAGS_ID && holder instanceof IjwfpsEntityFlagBridge bridge) {
            Object value = this.getItem(accessor).getValue();
            if (value instanceof Byte b) {
                bridge.ijwfps$setClientGlowingFlag((b.byteValue() & 64) != 0);
            }
        }
        holder.onSyncedDataUpdated(accessor);
    }
}
