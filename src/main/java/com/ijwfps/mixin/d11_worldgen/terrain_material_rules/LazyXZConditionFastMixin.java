package com.ijwfps.mixin.d11_worldgen.terrain_material_rules;

import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces boxed {@code @Nullable Boolean result} in {@link MaterialRuleContext.LazyXZCondition}
 * with a primitive {@code boolean}, eliminating G1GC reference write barriers on XZ rule conditions
 * (RFC-036).
 */
@Mixin(MaterialRuleContext.LazyXZCondition.class)
public abstract class LazyXZConditionFastMixin {
    @Shadow
    @Final
    protected MaterialRuleContext context;

    @Shadow
    private long lastUpdate;

    @Shadow
    protected abstract boolean compute();

    @Unique
    private boolean ijwfps$result;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initLazyXZ(CallbackInfo ci) {
        this.ijwfps$result = false;
    }

    /**
     * @author IJWFPS
     * @reason Use primitive boolean result field instead of boxed Boolean reference.
     */
    @Overwrite
    public boolean test() {
        long lastContextUpdate = ((MaterialRuleContextUpdateAccessor) (Object) this.context).ijwfps$lastUpdateXZ();
        if (lastContextUpdate == this.lastUpdate) {
            return this.ijwfps$result;
        }
        this.lastUpdate = lastContextUpdate;
        boolean computed = this.compute();
        this.ijwfps$result = computed;
        return computed;
    }
}
