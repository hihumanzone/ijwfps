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
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Controls conditional mixin application for cross-mod compatibility and minimal ASM hooks.
 */
public final class IjwfpsMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PREFIX = "com.ijwfps.mixin.";
    private static final String SMALL_TAG_MAP_INTERNAL = "com/ijwfps/core/nbt/IjwfpsSmallTagMap";
    private static final String SODIUM_BLOCK_RENDERER_DESC_PREFIX =
            "(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;)";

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
        int lastDot = rel.lastIndexOf('.');
        String simpleName = lastDot >= 0 ? rel.substring(lastDot + 1) : rel;

        if (rel.startsWith("compat.sodium.") && !IjwfpsConfig.SODIUM_LOADED) {
            return false;
        }
        if (rel.startsWith("compat.moreculling.")
                && !(IjwfpsConfig.MORE_CULLING_LOADED && IjwfpsConfig.SODIUM_LOADED)) {
            return false;
        }
        if (rel.startsWith("compat.lithium.") && !IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if ("SimpleBitStorageNoValidationMixin".equals(simpleName) && IjwfpsConfig.LITHIUM_LOADED) {
            return false;
        }
        if (("BufferBuilderFastMixin".equals(simpleName) || "ModelPartCubeCompileFastMixin".equals(simpleName))
                && (IjwfpsConfig.SODIUM_LOADED || IjwfpsConfig.IRIS_LOADED)) {
            return false;
        }
        if (("VertexConsumerPutBakedQuadMixin".equals(simpleName)
                        || "VertexConsumerMatrixFastMixin".equals(simpleName)
                        || "LevelRendererChunkDrawMixin".equals(simpleName)
                        || "SectionRenderDispatcherMixin".equals(simpleName)
                        || "PoseStackPoseAccessor".equals(simpleName)
                        || "ChunkSectionInfoFastWriteMixin".equals(simpleName)
                        || "IndexedDrawFastWriteMixin".equals(simpleName)
                        || "UberGpuBufferMixin".equals(simpleName))
                && IjwfpsConfig.SODIUM_LOADED) {
            return false;
        }
        return true;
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
        }
    }

    private static void rewriteLithiumCompoundTagAllocators(String targetClassName, ClassNode targetClass) {
        int rewritten = 0;
        for (MethodNode mn : targetClass.methods) {
            if (!"(Ljava/util/Map;)Ljava/util/Map;".equals(mn.desc)) {
                continue;
            }
            if (mn.name.endsWith("$createEmptyObject2ObjectOpenHashMap")
                    || "createEmptyObject2ObjectOpenHashMap".equals(mn.name)) {
                boolean isStatic = (mn.access & Opcodes.ACC_STATIC) != 0;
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
                mn.maxLocals = isStatic ? 1 : 2;
                rewritten++;
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS redirected Lithium {}::{} to lazy IjwfpsSmallTagMap",
                        targetClassName,
                        mn.name);
            } else if (mn.name.endsWith("$shallowCopyToObject2ObjectOpenHashMap")
                    || "shallowCopyToObject2ObjectOpenHashMap".equals(mn.name)) {
                if ((mn.access & Opcodes.ACC_STATIC) != 0) {
                    IjwfpsConfig.LOGGER.warn(
                            "IJWFPS skipped static shallowCopy hook {}::{} (unexpected signature)",
                            targetClassName,
                            mn.name);
                    continue;
                }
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
                    IjwfpsConfig.LOGGER.warn(
                            "IJWFPS could not locate Map field in {}::{}", targetClassName, mn.name);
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
                rewritten++;
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS redirected Lithium {}::{} shallowCopy to lazy IjwfpsSmallTagMap",
                        targetClassName,
                        mn.name);
            }
        }
        if (rewritten == 0) {
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS did not find expected Lithium CompoundTag allocator hooks on {}", targetClassName);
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
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS could not locate Sodium ModelCuboid field on {}; ModelPart batching will fall back cleanly",
                    targetClassName);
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
                return;
            }
        }
        IjwfpsConfig.LOGGER.warn("IJWFPS could not locate ijwfps$getSodiumCuboid stub on {}", targetClassName);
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
            IjwfpsConfig.LOGGER.warn("IJWFPS could not locate cached lambda fields on {}", targetClassName);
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
                    if ("test".equals(ind.name)
                            && (SODIUM_BLOCK_RENDERER_DESC_PREFIX + "Ljava/util/function/Predicate;").equals(ind.desc)) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(
                                        Opcodes.GETFIELD, targetClass.name, predField.name, predField.desc));
                        replaced++;
                    } else if ("emit".equals(ind.name)
                            && (SODIUM_BLOCK_RENDERER_DESC_PREFIX
                                            + "Lnet/caffeinemc/mods/sodium/client/services/PlatformModelEmitter$Bufferer;")
                                    .equals(ind.desc)) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(
                                        Opcodes.GETFIELD, targetClass.name, bufField.name, bufField.desc));
                        replaced++;
                    }
                }
            }
            if (replaced != 2) {
                IjwfpsConfig.LOGGER.warn(
                        "IJWFPS expected 2 capturing lambdas in {}::{} but replaced {}",
                        targetClassName,
                        mn.name,
                        replaced);
            } else {
                IjwfpsConfig.LOGGER.debug(
                        "IJWFPS replaced {} invokedynamic lambdas with cached fields in {}::{}",
                        replaced,
                        targetClassName,
                        mn.name);
            }
        }
    }
}
