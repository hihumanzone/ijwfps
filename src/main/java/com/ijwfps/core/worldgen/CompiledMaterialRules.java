package com.ijwfps.core.worldgen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.jspecify.annotations.Nullable;

/**
 * Specialized non-capturing compiled {@link RuleEvaluator} implementations flattening nested
 * {@link SequenceRule} chains, stripping provably dead {@link #NULL_EVALUATOR} rules, and fusing
 * {@code ConditionRule(cond, BlockRule(state))} into single-dispatch leaf evaluators (RFC-034,
 * RFC-036).
 */
public final class CompiledMaterialRules {
    /** Sentinel evaluator that unconditionally returns {@code null} (e.g., empty ore-vein chunks). */
    public static final RuleEvaluator NULL_EVALUATOR = new NullEvaluator();

    private CompiledMaterialRules() {}

    public static RuleEvaluator compileSequence(List<MaterialRule> rules, MaterialRuleContext context) {
        int n = rules.size();
        if (n == 0) {
            return NULL_EVALUATOR;
        }
        if (n == 1) {
            return rules.get(0).compile(context);
        }
        ArrayList<RuleEvaluator> flat = new ArrayList<>(n * 2);
        flattenInto(rules, context, flat);
        int flatSize = flat.size();
        if (flatSize == 0) {
            return NULL_EVALUATOR;
        }
        if (flatSize == 1) {
            return flat.get(0);
        }
        if (flatSize == 2) {
            return new PairSequenceEvaluator(flat.get(0), flat.get(1));
        }
        return new FlatSequenceEvaluator(flat.toArray(new RuleEvaluator[0]));
    }

    private static void flattenInto(List<MaterialRule> rules, MaterialRuleContext context, List<RuleEvaluator> out) {
        for (int i = 0, len = rules.size(); i < len; i++) {
            MaterialRule r = rules.get(i);
            if (r instanceof SequenceRule nested) {
                flattenInto(nested.sequence(), context, out);
            } else {
                RuleEvaluator compiled = r.compile(context);
                if (compiled == NULL_EVALUATOR) {
                    continue;
                }
                if (compiled instanceof FlatSequenceEvaluator sub) {
                    for (RuleEvaluator child : sub.rules) {
                        out.add(child);
                    }
                } else if (compiled instanceof PairSequenceEvaluator pair) {
                    out.add(pair.first);
                    out.add(pair.second);
                } else {
                    out.add(compiled);
                }
                // An unconditional BlockRule always returns a non-null BlockState; any subsequent
                // rules in the same sequence are strictly unreachable.
                if (compiled instanceof BlockRule) {
                    break;
                }
            }
        }
    }

    public static RuleEvaluator compileCondition(
            ConditionEvaluator condition, MaterialRule thenRunRule, MaterialRuleContext context) {
        if (thenRunRule instanceof BlockRule blockRule) {
            BlockState state = blockRule.resultState();
            return state == null ? NULL_EVALUATOR : new ConditionBlockEvaluator(condition, state);
        }
        RuleEvaluator thenRun = thenRunRule.compile(context);
        if (thenRun == NULL_EVALUATOR) {
            return NULL_EVALUATOR;
        }
        if (thenRun instanceof BlockRule blockRule) {
            BlockState state = blockRule.resultState();
            return state == null ? NULL_EVALUATOR : new ConditionBlockEvaluator(condition, state);
        }
        return new ConditionEvaluatorRule(condition, thenRun);
    }

    private static final class NullEvaluator implements RuleEvaluator {
        @Override
        public @Nullable BlockState tryApply(int blockX, int blockY, int blockZ) {
            return null;
        }
    }

    public static final class ConditionBlockEvaluator implements RuleEvaluator {
        private final ConditionEvaluator condition;
        private final BlockState state;

        ConditionBlockEvaluator(ConditionEvaluator condition, BlockState state) {
            this.condition = condition;
            this.state = state;
        }

        @Override
        public @Nullable BlockState tryApply(int blockX, int blockY, int blockZ) {
            return this.condition.test() ? this.state : null;
        }
    }

    public static final class ConditionEvaluatorRule implements RuleEvaluator {
        private final ConditionEvaluator condition;
        private final RuleEvaluator thenRun;

        ConditionEvaluatorRule(ConditionEvaluator condition, RuleEvaluator thenRun) {
            this.condition = condition;
            this.thenRun = thenRun;
        }

        @Override
        public @Nullable BlockState tryApply(int blockX, int blockY, int blockZ) {
            return this.condition.test() ? this.thenRun.tryApply(blockX, blockY, blockZ) : null;
        }
    }

    public static final class PairSequenceEvaluator implements RuleEvaluator {
        final RuleEvaluator first;
        final RuleEvaluator second;

        PairSequenceEvaluator(RuleEvaluator first, RuleEvaluator second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public @Nullable BlockState tryApply(int blockX, int blockY, int blockZ) {
            BlockState s = this.first.tryApply(blockX, blockY, blockZ);
            return s != null ? s : this.second.tryApply(blockX, blockY, blockZ);
        }
    }

    public static final class FlatSequenceEvaluator implements RuleEvaluator {
        final RuleEvaluator[] rules;

        FlatSequenceEvaluator(RuleEvaluator[] rules) {
            this.rules = rules;
        }

        @Override
        public @Nullable BlockState tryApply(int blockX, int blockY, int blockZ) {
            RuleEvaluator[] arr = this.rules;
            for (int i = 0, len = arr.length; i < len; i++) {
                BlockState state = arr[i].tryApply(blockX, blockY, blockZ);
                if (state != null) {
                    return state;
                }
            }
            return null;
        }
    }
}
