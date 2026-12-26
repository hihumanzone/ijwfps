package com.ijwfps.mixin.d11_worldgen.terrain_material_rules;

import com.ijwfps.core.worldgen.CompiledMaterialRules;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fuses {@code ConditionRule(cond, BlockRule(state))} into a single non-capturing leaf evaluator
 * and propagates {@code NULL_EVALUATOR} short-circuiting (RFC-036).
 */
@Mixin(ConditionRule.class)
public abstract class ConditionRuleFastMixin {
    @Shadow
    @Final
    private MaterialCondition ifTrue;

    @Shadow
    @Final
    private MaterialRule thenRun;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void ijwfps$compileFusedCondition(MaterialRuleContext context, CallbackInfoReturnable<RuleEvaluator> cir) {
        cir.setReturnValue(CompiledMaterialRules.compileCondition(this.ifTrue.compile(context), this.thenRun, context));
    }
}
