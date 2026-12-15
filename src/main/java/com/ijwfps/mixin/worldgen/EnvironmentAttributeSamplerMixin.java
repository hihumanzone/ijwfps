package com.ijwfps.mixin.worldgen;

import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeLayer;
import net.minecraft.world.attribute.SpatialAttributeInterpolator;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces {@code ImmutableList.iterator()} allocation inside
 * {@code EnvironmentAttributeSystem$ValueSampler} with direct indexed traversal.
 */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$ValueSampler")
public abstract class EnvironmentAttributeSamplerMixin<Value> {
    @Shadow
    @Final
    private EnvironmentAttribute<Value> attribute;

    @Shadow
    @Final
    private Value baseValue;

    @Shadow
    private List<EnvironmentAttributeLayer<Value>> layers;

    @Shadow
    private int cacheTickId;

    /**
     * @author IJWFPS
     * @reason Use indexed loop over RandomAccess layer lists to eliminate ImmutableList iterator and CallbackInfoReturnable allocations.
     */
    @Overwrite
    private Value computeValuePositional(Vec3 pos, SpatialAttributeInterpolator interpolator) {
        List<EnvironmentAttributeLayer<Value>> list = this.layers;
        Value val = this.baseValue;
        if (list instanceof RandomAccess) {
            for (int i = 0, n = list.size(); i < n; i++) {
                val = applyLayerPositional(list.get(i), val, pos, interpolator);
            }
        } else {
            for (EnvironmentAttributeLayer<Value> layer : list) {
                val = applyLayerPositional(layer, val, pos, interpolator);
            }
        }
        return this.attribute.sanitizeValue(val);
    }

    /**
     * @author IJWFPS
     * @reason Use indexed loop over RandomAccess layer lists to eliminate ImmutableList iterator and CallbackInfoReturnable allocations.
     */
    @Overwrite
    private Value computeValueNotPositional() {
        List<EnvironmentAttributeLayer<Value>> list = this.layers;
        Value val = this.baseValue;
        if (list instanceof RandomAccess) {
            for (int i = 0, n = list.size(); i < n; i++) {
                val = applyLayerNonPositional(list.get(i), val);
            }
        } else {
            for (EnvironmentAttributeLayer<Value> layer : list) {
                val = applyLayerNonPositional(layer, val);
            }
        }
        return this.attribute.sanitizeValue(val);
    }

    @Unique
    private Value applyLayerPositional(
            EnvironmentAttributeLayer<Value> layer,
            Value val,
            Vec3 pos,
            SpatialAttributeInterpolator interpolator) {
        if (layer instanceof EnvironmentAttributeLayer.Constant<Value> c) {
            return c.applyConstant(val);
        }
        if (layer instanceof EnvironmentAttributeLayer.TimeBased<Value> t) {
            return t.applyTimeBased(val, this.cacheTickId);
        }
        if (layer instanceof EnvironmentAttributeLayer.Positional<Value> p) {
            return p.applyPositional(val, Objects.requireNonNull(pos), interpolator);
        }
        throw new MatchException(null, null);
    }

    @Unique
    private Value applyLayerNonPositional(EnvironmentAttributeLayer<Value> layer, Value val) {
        if (layer instanceof EnvironmentAttributeLayer.Constant<Value> c) {
            return c.applyConstant(val);
        }
        if (layer instanceof EnvironmentAttributeLayer.TimeBased<Value> t) {
            return t.applyTimeBased(val, this.cacheTickId);
        }
        if (layer instanceof EnvironmentAttributeLayer.Positional<?>) {
            return val;
        }
        throw new MatchException(null, null);
    }
}
