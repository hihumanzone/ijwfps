package com.ijwfps.mixin.d11_worldgen.terrain_material_rules;

import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Package-private accessor exposing {@code lastUpdateXZ} and {@code lastUpdateY} counters on
 * {@link MaterialRuleContext} for primitive {@code LazyYCondition}/{@code LazyXZCondition} fast
 * paths (RFC-036).
 */
@Mixin(MaterialRuleContext.class)
public interface MaterialRuleContextUpdateAccessor {
    @Accessor("lastUpdateXZ")
    long ijwfps$lastUpdateXZ();

    @Accessor("lastUpdateY")
    long ijwfps$lastUpdateY();
}
