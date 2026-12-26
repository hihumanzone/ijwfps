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
 * Replaces boxed {@code @Nullable Boolean result} in {@link MaterialRuleContext.LazyYCondition}
 * with a primitive {@code boolean}, eliminating ~1M G1GC SATB/card-mark reference write barriers
 * per chunk (RFC-036).
 */
@Mixin(MaterialRuleContext.LazyYCondition.class)
public abstract class LazyYConditionFastMixin {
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
    private void ijwfps$initLazyY(CallbackInfo ci) {
        this.ijwfps$result = false;
    }

    /**
     * @author IJWFPS
     * @reason Use primitive boolean result field instead of boxed Boolean reference (eliminates G1GC write barrier).
     */
    @Overwrite
    public boolean test() {
        long lastContextUpdate = ((MaterialRuleContextUpdateAccessor) (Object) this.context).ijwfps$lastUpdateY();
        if (lastContextUpdate == this.lastUpdate) {
            return this.ijwfps$result;
        }
        this.lastUpdate = lastContextUpdate;
        boolean computed = this.compute();
        this.ijwfps$result = computed;
        return computed;
    }
}
