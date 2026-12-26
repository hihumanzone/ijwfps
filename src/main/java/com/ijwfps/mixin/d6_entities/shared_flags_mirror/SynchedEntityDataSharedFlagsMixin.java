package com.ijwfps.mixin.d6_entities.shared_flags_mirror;

import com.ijwfps.bridge.entity.EntitySharedFlagsAccess;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guarantees {@link EntitySharedFlagsAccess} mirror consistency even if a modded {@code Entity}
 * subclass writes {@code DATA_SHARED_FLAGS_ID} directly via {@link SynchedEntityData#set} or
 * overrides {@code onSyncedDataUpdated} without calling {@code super}.
 */
@Mixin(SynchedEntityData.class)
public abstract class SynchedEntityDataSharedFlagsMixin {
    @Shadow
    @Final
    private SyncedDataHolder entity;

    @Inject(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V", at = @At("RETURN"))
    private <T> void ijwfps$mirrorDirectSet(EntityDataAccessor<T> accessor, T value, boolean force, CallbackInfo ci) {
        if (accessor.id() == 0 && value instanceof Byte b && this.entity instanceof EntitySharedFlagsAccess access) {
            access.ijwfps$setSharedFlagsMirror(b);
        }
    }

    @Inject(method = "assignValue", at = @At("RETURN"))
    private <T> void ijwfps$mirrorAssignValue(
            SynchedEntityData.DataItem<T> dataItem, SynchedEntityData.DataValue<?> entry, CallbackInfo ci) {
        if (dataItem.getAccessor().id() == 0
                && entry.value() instanceof Byte b
                && this.entity instanceof EntitySharedFlagsAccess access) {
            access.ijwfps$setSharedFlagsMirror(b);
        }
    }
}
