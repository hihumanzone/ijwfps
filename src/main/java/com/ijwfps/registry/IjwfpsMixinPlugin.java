package com.ijwfps.registry;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.bridge.asm.AsmPostApplyHooks;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Declarative Mixin configuration plugin backed by {@link FeatureRegistry},
 * {@link ExternalOverrideReader}, and {@link FeatureResolver}.
 */
public final class IjwfpsMixinPlugin implements IMixinConfigPlugin {
    private FeatureResolver.ResolutionResult resolution;

    @Override
    public void onLoad(String mixinPackage) {
        ModEnvironment env = ModEnvironment.fromFabricLoader();
        ExternalOverrideReader.OverrideSet overrides = ExternalOverrideReader.fromFabricLoader();
        this.resolution = FeatureResolver.resolve(FeatureRegistry.all(), env, overrides);
        IjwfpsRuntime.setResolution(this.resolution);

        for (String warn : this.resolution.warnings()) {
            IjwfpsConfig.LOGGER.warn("[IJWFPS] {}", warn);
        }
        for (String info : this.resolution.overrideLogs()) {
            IjwfpsConfig.LOGGER.info("[IJWFPS] {}", info);
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (this.resolution == null) {
            return true;
        }
        return this.resolution.isMixinEnabled(mixinClassName);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        AsmPostApplyHooks.postApply(targetClassName, targetClass, mixinClassName);
    }
}
