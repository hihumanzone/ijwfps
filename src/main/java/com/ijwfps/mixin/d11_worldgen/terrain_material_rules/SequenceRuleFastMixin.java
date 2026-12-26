package com.ijwfps.mixin.d11_worldgen.terrain_material_rules;

import com.ijwfps.core.worldgen.CompiledMaterialRules;
import java.util.List;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Flattens nested {@link SequenceRule} hierarchies and strips dead {@code NULL_EVALUATOR} nodes
 * into flat specialized evaluators (RFC-036).
 */
@Mixin(SequenceRule.class)
public abstract class SequenceRuleFastMixin {
    @Shadow
    @Final
    private List<MaterialRule> sequence;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void ijwfps$compileFlatSequence(MaterialRuleContext context, CallbackInfoReturnable<RuleEvaluator> cir) {
        cir.setReturnValue(CompiledMaterialRules.compileSequence(this.sequence, context));
    }
}
