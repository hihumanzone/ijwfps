package com.ijwfps.mixin;

import com.ijwfps.IjwfpsConfig;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Controls conditional mixin application for cross-mod compatibility and per-module safety toggles.
 */
public final class IjwfpsMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PREFIX = "com.ijwfps.mixin.";

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.startsWith(MIXIN_PREFIX)) {
            return true;
        }
        String rel = mixinClassName.substring(MIXIN_PREFIX.length());
        int dot = rel.indexOf('.');
        String category = dot >= 0 ? rel.substring(0, dot) : "core";
        String simpleName = dot >= 0 ? rel.substring(dot + 1) : rel;
        int inner = simpleName.lastIndexOf('.');
        if (inner >= 0) {
            simpleName = simpleName.substring(inner + 1);
        }
        if (rel.startsWith("compat.iris.") && !IjwfpsConfig.IRIS_LOADED) {
            return false;
        }
        if (rel.startsWith("compat.sodium.") && !IjwfpsConfig.SODIUM_LOADED) {
            return false;
        }
        if (rel.startsWith("compat.moreculling.")
                && !(IjwfpsConfig.MORE_CULLING_LOADED && IjwfpsConfig.SODIUM_LOADED)) {
            return false;
        }
        if (rel.startsWith("compat.ixeris.") && !IjwfpsConfig.IXERIS_LOADED) {
            return false;
        }
        if (rel.startsWith("compat.lithium.") && !IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if ("LevelChunkTicksLazyMixin".equals(simpleName) && IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if (("VulkanDevicePipelineCacheMixin".equals(simpleName)
                        || "VulkanRenderPipelineCacheMixin".equals(simpleName))
                && IjwfpsConfig.IRIS_LOADED) {
            return false;
        }
        if ("IrisVulkanDevicePipelineCacheMixin".equals(simpleName) && !IjwfpsConfig.IRIS_LOADED) {
            return false;
        }
        if (("BufferBuilderFastMixin".equals(simpleName) || "ModelPartCubeCompileFastMixin".equals(simpleName))
                && (IjwfpsConfig.SODIUM_LOADED || IjwfpsConfig.IRIS_LOADED)) {
            return false;
        }
        if (("VertexConsumerPutBakedQuadMixin".equals(simpleName)
                        || "VertexConsumerMatrixFastMixin".equals(simpleName)
                        || "LevelRendererChunkDrawMixin".equals(simpleName)
                        || "SectionRenderDispatcherMixin".equals(simpleName))
                && IjwfpsConfig.SODIUM_LOADED) {
            return false;
        }
        return IjwfpsConfig.isModuleEnabled(category, simpleName);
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
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
