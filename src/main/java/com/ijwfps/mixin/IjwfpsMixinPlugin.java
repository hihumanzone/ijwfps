package com.ijwfps.mixin;

import com.ijwfps.IjwfpsConfig;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Controls conditional mixin application for cross-mod compatibility and per-module safety toggles.
 */
public final class IjwfpsMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PREFIX = "com.ijwfps.mixin.";
    private static final String SMALL_TAG_MAP_INTERNAL = "com/ijwfps/core/nbt/IjwfpsSmallTagMap";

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
        int lastDot = rel.lastIndexOf('.');
        String subCategory = lastDot > dot ? rel.substring(0, lastDot) : category;
        String simpleName = lastDot >= 0 ? rel.substring(lastDot + 1) : rel;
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
        if ("CompressionEncoderFastMixin".equals(simpleName) && IjwfpsConfig.KRYPTON_LOADED) {
            return false;
        }
        if ("LevelChunkTicksLazyMixin".equals(simpleName) && IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if ("SimpleBitStorageNoValidationMixin".equals(simpleName) && IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if ("DataLayerStorageMapMixin".equals(simpleName)
                || "BlockDataLayerStorageMapMixin".equals(simpleName)
                || "SkyDataLayerStorageMapMixin".equals(simpleName)
                || "SkyLightSectionStorageMixin".equals(simpleName)) {
            return IjwfpsConfig.isFeatureEnabled("lightingSnapshot")
                    && IjwfpsConfig.isModuleEnabled("lighting", "lighting", "DataLayerStorageMapMixin")
                    && IjwfpsConfig.isModuleEnabled("lighting", "lighting", "BlockDataLayerStorageMapMixin")
                    && IjwfpsConfig.isModuleEnabled("lighting", "lighting", "SkyDataLayerStorageMapMixin")
                    && IjwfpsConfig.isModuleEnabled("lighting", "lighting", "SkyLightSectionStorageMixin");
        }
        if ("ChannelFastMixin".equals(simpleName) || "LibraryChannelPoolMixin".equals(simpleName)) {
            return IjwfpsConfig.isFeatureEnabled("audioPool")
                    && IjwfpsConfig.isModuleEnabled("audio", "audio", "ChannelFastMixin")
                    && IjwfpsConfig.isModuleEnabled("audio", "audio", "LibraryChannelPoolMixin");
        }
        if ("FrameGraphBuilderFastMixin".equals(simpleName)
                && !IjwfpsConfig.isFeatureEnabled("frameGraphPool")) {
            return false;
        }
        if (("GoalSelectorFastMixin".equals(simpleName)
                        || "MobDespawnFastMixin".equals(simpleName)
                        || "LivingEntityPushFastMixin".equals(simpleName))
                && !IjwfpsConfig.isFeatureEnabled("entityAiFast")) {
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
        if (("VulkanCommandEncoderPipelineMixin".equals(simpleName)
                        || "VulkanGpuSurfaceAcquireMixin".equals(simpleName))
                && !IjwfpsConfig.isFeatureEnabled("vulkanPipelining")) {
            return false;
        }
        if (("VulkanGpuSurfaceBlitMixin".equals(simpleName)
                        || "D3D12GpuSurfaceBlitMixin".equals(simpleName)
                        || "VulkanCommandEncoderBlitMixin".equals(simpleName)
                        || "VulkanQueueSubmissionMixin".equals(simpleName))
                && !IjwfpsConfig.isFeatureEnabled("vulkanSurfaceBlit")) {
            return false;
        }
        return IjwfpsConfig.isModuleEnabled(category, subCategory, simpleName);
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
        if ("com.ijwfps.mixin.compat.lithium.LithiumCompoundTagSmallMapMixin".equals(mixinClassName)
                || "com.ijwfps.mixin.compat.lithium.LithiumCompoundTagTypeSmallMapMixin".equals(mixinClassName)) {
            rewriteLithiumCompoundTagAllocators(targetClassName, targetClass);
        } else if ("com.ijwfps.mixin.compat.sodium.SodiumCubeAccessMixin".equals(mixinClassName)) {
            rewriteSodiumCubeGetter(targetClassName, targetClass);
        } else if ("com.ijwfps.mixin.compat.sodium.SodiumBlockRendererLambdaMixin".equals(mixinClassName)) {
            rewriteBlockRendererLambdas(targetClassName, targetClass);
        } else if ("com.ijwfps.mixin.vulkan.VulkanCommandEncoderPipelineMixin".equals(mixinClassName)) {
            prependVulkanEncoderSubmitGuards(targetClassName, targetClass);
        } else if ("com.ijwfps.mixin.compat.sodium.SodiumTreePoolMixin".equals(mixinClassName)) {
            rewriteSodiumTreeArrayAlloc(targetClassName, targetClass);
        } else if ("com.ijwfps.mixin.worldgen.DensityBufferFastMixin".equals(mixinClassName)) {
            rewriteDensityBufferFloatAlloc(targetClassName, targetClass);
        }
    }

    private static void rewriteLithiumCompoundTagAllocators(String targetClassName, ClassNode targetClass) {
        for (MethodNode mn : targetClass.methods) {
            if (!"(Ljava/util/Map;)Ljava/util/Map;".equals(mn.desc)) {
                continue;
            }
            if (mn.name.endsWith("$createEmptyObject2ObjectOpenHashMap")
                    || "createEmptyObject2ObjectOpenHashMap".equals(mn.name)) {
                InsnList insns = new InsnList();
                insns.add(new TypeInsnNode(Opcodes.NEW, SMALL_TAG_MAP_INTERNAL));
                insns.add(new InsnNode(Opcodes.DUP));
                insns.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, SMALL_TAG_MAP_INTERNAL, "<init>", "()V", false));
                insns.add(new InsnNode(Opcodes.ARETURN));
                mn.instructions.clear();
                mn.instructions.add(insns);
                if (mn.tryCatchBlocks != null) {
                    mn.tryCatchBlocks.clear();
                }
                if (mn.localVariables != null) {
                    mn.localVariables.clear();
                }
                mn.maxStack = 2;
                mn.maxLocals = 1;
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS redirected Lithium {}::{} to lazy IjwfpsSmallTagMap",
                        targetClassName,
                        mn.name);
            } else if (mn.name.endsWith("$shallowCopyToObject2ObjectOpenHashMap")
                    || "shallowCopyToObject2ObjectOpenHashMap".equals(mn.name)) {
                FieldInsnNode tagsField = null;
                ListIterator<AbstractInsnNode> it = mn.instructions.iterator();
                while (it.hasNext()) {
                    AbstractInsnNode insn = it.next();
                    if (insn instanceof FieldInsnNode fn
                            && fn.getOpcode() == Opcodes.GETFIELD
                            && "Ljava/util/Map;".equals(fn.desc)) {
                        tagsField = fn;
                        break;
                    }
                }
                if (tagsField == null) {
                    continue;
                }
                InsnList insns = new InsnList();
                insns.add(new VarInsnNode(Opcodes.ALOAD, 0));
                insns.add(new FieldInsnNode(Opcodes.GETFIELD, tagsField.owner, tagsField.name, tagsField.desc));
                insns.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        SMALL_TAG_MAP_INTERNAL,
                        "shallowCopy",
                        "(Ljava/util/Map;)Ljava/util/Map;",
                        false));
                insns.add(new InsnNode(Opcodes.ARETURN));
                mn.instructions.clear();
                mn.instructions.add(insns);
                if (mn.tryCatchBlocks != null) {
                    mn.tryCatchBlocks.clear();
                }
                if (mn.localVariables != null) {
                    mn.localVariables.clear();
                }
                mn.maxStack = 1;
                mn.maxLocals = 2;
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS redirected Lithium {}::{} shallowCopy to lazy IjwfpsSmallTagMap",
                        targetClassName,
                        mn.name);
            }
        }
    }

    private static void rewriteSodiumCubeGetter(String targetClassName, ClassNode targetClass) {
        FieldNode cuboidField = null;
        for (FieldNode fn : targetClass.fields) {
            if ("Lnet/caffeinemc/mods/sodium/client/render/immediate/model/ModelCuboid;".equals(fn.desc)) {
                cuboidField = fn;
                break;
            }
        }
        if (cuboidField == null) {
            return;
        }
        for (MethodNode mn : targetClass.methods) {
            if ("ijwfps$getSodiumCuboid".equals(mn.name)
                    && "()Lnet/caffeinemc/mods/sodium/client/render/immediate/model/ModelCuboid;".equals(mn.desc)) {
                InsnList insns = new InsnList();
                insns.add(new VarInsnNode(Opcodes.ALOAD, 0));
                insns.add(new FieldInsnNode(Opcodes.GETFIELD, targetClass.name, cuboidField.name, cuboidField.desc));
                insns.add(new InsnNode(Opcodes.ARETURN));
                mn.instructions.clear();
                mn.instructions.add(insns);
                if (mn.tryCatchBlocks != null) {
                    mn.tryCatchBlocks.clear();
                }
                if (mn.localVariables != null) {
                    mn.localVariables.clear();
                }
                mn.maxStack = 1;
                mn.maxLocals = 1;
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS attached direct ModelCuboid getter to {}::{}", targetClassName, cuboidField.name);
                break;
            }
        }
    }

    private static void rewriteBlockRendererLambdas(String targetClassName, ClassNode targetClass) {
        FieldNode predField = null;
        FieldNode bufField = null;
        for (FieldNode fn : targetClass.fields) {
            if (fn.name.endsWith("ijwfps$cachedPredicate") && "Ljava/util/function/Predicate;".equals(fn.desc)) {
                predField = fn;
            } else if (fn.name.endsWith("ijwfps$cachedBufferer")
                    && "Lnet/caffeinemc/mods/sodium/client/services/PlatformModelEmitter$Bufferer;".equals(fn.desc)) {
                bufField = fn;
            }
        }
        if (predField == null || bufField == null) {
            return;
        }
        for (MethodNode mn : targetClass.methods) {
            if (!"renderModel".equals(mn.name)) {
                continue;
            }
            int replaced = 0;
            ListIterator<AbstractInsnNode> it = mn.instructions.iterator();
            while (it.hasNext()) {
                AbstractInsnNode insn = it.next();
                if (insn instanceof InvokeDynamicInsnNode ind) {
                    if ("test".equals(ind.name) && ind.desc.endsWith(")Ljava/util/function/Predicate;")) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(
                                        Opcodes.GETFIELD, targetClass.name, predField.name, predField.desc));
                        replaced++;
                    } else if ("emit".equals(ind.name)
                            && ind.desc.endsWith(
                                    ")Lnet/caffeinemc/mods/sodium/client/services/PlatformModelEmitter$Bufferer;")) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(
                                        Opcodes.GETFIELD, targetClass.name, bufField.name, bufField.desc));
                        replaced++;
                    }
                }
            }
            if (replaced > 0) {
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS replaced {} invokedynamic lambdas with cached fields in {}::{}",
                        replaced,
                        targetClassName,
                        mn.name);
            }
        }
    }

    private static void prependVulkanEncoderSubmitGuards(String targetClassName, ClassNode targetClass) {
        Set<String> guardedMethods = Set.of(
                "allocateAndBeginTransientCommandBuffer",
                "transientMemory",
                "queueForDestroy",
                "allocateDescriptorSet",
                "writeToBuffer",
                "writeToTexture",
                "waitSemaphore",
                "signalSemaphore",
                "execute",
                "createFence",
                "destroy");
        int patched = 0;
        for (MethodNode mn : targetClass.methods) {
            if (!guardedMethods.contains(mn.name)) {
                continue;
            }
            InsnList guard = new InsnList();
            guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
            guard.add(new MethodInsnNode(
                    Opcodes.INVOKEVIRTUAL, targetClass.name, "ijwfps$ensureSubmitBegun", "()V", false));
            mn.instructions.insert(guard);
            if (mn.maxStack < 1) {
                mn.maxStack = 1;
            }
            patched++;
        }
        IjwfpsConfig.LOGGER.debug(
                "IJWFPS prepended lazy submit-begin guard to {} methods in {}", patched, targetClassName);
    }

    private static void rewriteSodiumTreeArrayAlloc(String targetClassName, ClassNode targetClass) {
        for (MethodNode mn : targetClass.methods) {
            if (!"<init>".equals(mn.name)) {
                continue;
            }
            ListIterator<AbstractInsnNode> it = mn.instructions.iterator();
            while (it.hasNext()) {
                AbstractInsnNode insn = it.next();
                if (insn instanceof IntInsnNode push
                        && push.getOpcode() == Opcodes.SIPUSH
                        && push.operand == 4096) {
                    AbstractInsnNode next = push.getNext();
                    if (next instanceof IntInsnNode newArr
                            && newArr.getOpcode() == Opcodes.NEWARRAY
                            && newArr.operand == Opcodes.T_LONG) {
                        mn.instructions.remove(push);
                        mn.instructions.set(
                                newArr,
                                new MethodInsnNode(
                                        Opcodes.INVOKESTATIC,
                                        "com/ijwfps/core/compat/sodium/SodiumTreeArrayPool",
                                        "acquire",
                                        "()[J",
                                        false));
                        IjwfpsConfig.LOGGER.debug(
                                "IJWFPS replaced long[4096] in {}::{} with SodiumTreeArrayPool.acquire()",
                                targetClassName,
                                mn.name);
                        return;
                    }
                }
            }
        }
    }

    private static void rewriteDensityBufferFloatAlloc(String targetClassName, ClassNode targetClass) {
        for (MethodNode mn : targetClass.methods) {
            if (!"<init>".equals(mn.name) || !"(I)V".equals(mn.desc)) {
                continue;
            }
            ListIterator<AbstractInsnNode> it = mn.instructions.iterator();
            while (it.hasNext()) {
                AbstractInsnNode insn = it.next();
                if (insn instanceof IntInsnNode newArr
                        && newArr.getOpcode() == Opcodes.NEWARRAY
                        && newArr.operand == Opcodes.T_FLOAT) {
                    mn.instructions.set(
                            newArr,
                            new MethodInsnNode(
                                    Opcodes.INVOKESTATIC,
                                    "com/ijwfps/core/worldgen/IjwfpsDensityFloatPool",
                                    "allocOrTakePending",
                                    "(I)[F",
                                    false));
                    IjwfpsConfig.LOGGER.debug(
                            "IJWFPS redirected float[] allocation in {}::{} to IjwfpsDensityFloatPool",
                            targetClassName,
                            mn.desc);
                    return;
                }
            }
        }
    }
}
