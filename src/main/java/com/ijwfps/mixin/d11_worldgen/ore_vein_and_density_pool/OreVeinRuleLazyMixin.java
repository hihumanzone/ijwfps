package com.ijwfps.mixin.d11_worldgen.ore_vein_and_density_pool;

import com.ijwfps.bridge.worldgen.IjwfpsDensityGetterAccess;
import com.ijwfps.core.worldgen.CompiledMaterialRules;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialRules;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates eager 98,304-float {@code richness} prefill and per-block evaluation in
 * {@link OreVeinRule#compile(MaterialRuleContext)} on the ~90% of chunks where {@code density <= 0}
 * everywhere, and defers {@code richness} prefill on vein chunks until an actual vein voxel passes
 * its density probability check (RFC-034).
 */
@Mixin(OreVeinRule.class)
public abstract class OreVeinRuleLazyMixin {
    @Unique
    private static final Identifier IJWFPS_ORE_ID = Identifier.withDefaultNamespace("ore");

    @Shadow
    @Final
    private BlockState oreBlock;

    @Shadow
    @Final
    private BlockState rawOreBlock;

    @Shadow
    @Final
    private BlockState fillerBlock;

    @Shadow
    @Final
    private float rawOreChance;

    @Shadow
    @Final
    private DensityFunction density;

    @Shadow
    @Final
    private DensityFunction richness;

    @Shadow
    @Final
    private DensityFunction fillerGap;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void ijwfps$compileLazyOreVein(MaterialRuleContext context, CallbackInfoReturnable<RuleEvaluator> cir) {
        MaterialRules.DensityGetter densitySampler = context.getDensitiesInChunk(this.density, true);
        if (densitySampler instanceof IjwfpsDensityGetterAccess access && !access.ijwfps$hasAnyPositivePrefilled()) {
            cir.setReturnValue(CompiledMaterialRules.NULL_EVALUATOR);
            return;
        }
        MaterialRules.DensityGetter richnessSampler = context.getDensitiesInChunk(this.richness, false);
        MaterialRules.DensityGetter fillerGapSampler = context.getDensitiesInChunk(this.fillerGap, false);
        PositionalRandomFactory randomFactory = context.getOrCreateRandomFactory(IJWFPS_ORE_ID);
        IjwfpsDensityGetterAccess richnessAccess = richnessSampler instanceof IjwfpsDensityGetterAccess ra ? ra : null;
        BlockState ore = this.oreBlock;
        BlockState rawOre = this.rawOreBlock;
        BlockState filler = this.fillerBlock;
        float rawChance = this.rawOreChance;
        cir.setReturnValue((blockX, blockY, blockZ) -> {
            float d = densitySampler.get();
            if (d <= 0.0F) {
                return null;
            }
            RandomSource random = randomFactory.at(blockX, blockY, blockZ);
            if (random.nextFloat() > d) {
                return null;
            }
            if (richnessAccess != null) {
                richnessAccess.ijwfps$ensurePrefilled();
            }
            float r = richnessSampler.get();
            if (random.nextFloat() < r && fillerGapSampler.get() < 0.0F) {
                return random.nextFloat() < rawChance ? rawOre : ore;
            }
            return filler;
        });
    }
}
