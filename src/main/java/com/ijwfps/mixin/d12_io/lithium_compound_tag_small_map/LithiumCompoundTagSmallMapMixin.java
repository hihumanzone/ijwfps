package com.ijwfps.mixin.d12_io.lithium_compound_tag_small_map;

import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces Lithium's eager 32-slot {@code Object2ObjectOpenHashMap} allocations in
 * {@link CompoundTag#copy()}, {@code <init>()}, and {@code shallowCopy()} with lazy 4-slot
 * {@link IjwfpsSmallTagMap} instances (via priority 1100 {@code @Overwrite} + post-apply bytecode
 * tightening in {@code IjwfpsMixinPlugin}).
 */
@Mixin(value = CompoundTag.class, priority = 1100)
public abstract class LithiumCompoundTagSmallMapMixin {
    @Shadow
    @Final
    private Map<String, Tag> tags;

    /**
     * @author IJWFPS
     * @reason Deep-copy tags with lazy IjwfpsSmallTagMap (0 arrays when empty, compact arrays for <=4 entries).
     */
    @Overwrite
    public CompoundTag copy() {
        return new CompoundTag(IjwfpsSmallTagMap.deepCopyTags(this.tags));
    }
}
