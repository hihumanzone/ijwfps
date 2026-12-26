package com.ijwfps.mixin.d6_entities.sodium_entity_batch;

import com.ijwfps.bridge.render.IjwfpsSodiumCubeAccess;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Exposes Sodium's {@code sodium$cuboid} field via {@code IjwfpsMixinPlugin.postApply} direct
 * {@code GETFIELD} bytecode rewrite, enabling {@link SodiumModelPartCompileFastMixin} to batch
 * emit all cuboids of a {@link ModelPart} without calling {@code CubeMixin.onCompile}.
 */
@Mixin(value = ModelPart.Cube.class, priority = 1100)
public abstract class SodiumCubeAccessMixin implements IjwfpsSodiumCubeAccess {
    @Override
    public ModelCuboid ijwfps$getSodiumCuboid() {
        return null;
    }
}
