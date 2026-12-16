package com.ijwfps.mixin.compat.lithium;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Anchors {@code IjwfpsMixinPlugin.postApply} for {@code net.minecraft.nbt.CompoundTag$1}
 * (NBTTagCompound deserialization loader) so Lithium's {@code createEmptyObject2ObjectOpenHashMap}
 * returns a lazy {@code IjwfpsSmallTagMap}.
 */
@Mixin(targets = "net.minecraft.nbt.CompoundTag$1", priority = 1100)
public abstract class LithiumCompoundTagTypeSmallMapMixin {}
