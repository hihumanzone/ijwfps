package com.ijwfps.bridge.asm;

import com.ijwfps.IjwfpsConfig;
import java.util.ListIterator;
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

/**
 * Isolated Layer-2 ASM {@code postApply} bytecode hooks for companion-mod seams that cannot be
 * expressed with standard Mixin injectors. Every hook verifies exact bytecode descriptors and
 * falls back safely with a {@code WARN} if an upstream mod updates its internal shape.
 */
public final class AsmPostApplyHooks {
    private static final String SMALL_TAG_MAP_INTERNAL = "com/ijwfps/core/collections/IjwfpsSmallTagMap";
    private static final String SODIUM_BLOCK_RENDERER_DESC_PREFIX =
            "(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;)";

    private static final String LITHIUM_COMPOUND_TAG_MIXIN =
            "com.ijwfps.mixin.d12_io.lithium_compound_tag_small_map.LithiumCompoundTagSmallMapMixin";
    private static final String LITHIUM_COMPOUND_TAG_TYPE_MIXIN =
            "com.ijwfps.mixin.d12_io.lithium_compound_tag_small_map.LithiumCompoundTagTypeSmallMapMixin";
    private static final String SODIUM_CUBE_ACCESS_MIXIN =
            "com.ijwfps.mixin.d6_entities.sodium_entity_batch.SodiumCubeAccessMixin";
    private static final String SODIUM_BLOCK_RENDERER_LAMBDA_MIXIN =
            "com.ijwfps.mixin.d5_meshing.sodium_block_renderer_lambdas.SodiumBlockRendererLambdaMixin";

    private AsmPostApplyHooks() {}

    public static void postApply(String targetClassName, ClassNode targetClass, String mixinClassName) {
        if (LITHIUM_COMPOUND_TAG_MIXIN.equals(mixinClassName)
                || LITHIUM_COMPOUND_TAG_TYPE_MIXIN.equals(mixinClassName)) {
            rewriteLithiumCompoundTagAllocators(targetClassName, targetClass);
        } else if (SODIUM_CUBE_ACCESS_MIXIN.equals(mixinClassName)) {
            rewriteSodiumCubeGetter(targetClassName, targetClass);
        } else if (SODIUM_BLOCK_RENDERER_LAMBDA_MIXIN.equals(mixinClassName)) {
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
                        "IJWFPS redirected Lithium {}::{} to lazy IjwfpsSmallTagMap", targetClassName, mn.name);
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
                    IjwfpsConfig.LOGGER.warn("IJWFPS could not locate Map field in {}::{}", targetClassName, mn.name);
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
                            && (SODIUM_BLOCK_RENDERER_DESC_PREFIX + "Ljava/util/function/Predicate;")
                                    .equals(ind.desc)) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(Opcodes.GETFIELD, targetClass.name, predField.name, predField.desc));
                        replaced++;
                    } else if ("emit".equals(ind.name)
                            && (SODIUM_BLOCK_RENDERER_DESC_PREFIX
                                            + "Lnet/caffeinemc/mods/sodium/client/services/PlatformModelEmitter$Bufferer;")
                                    .equals(ind.desc)) {
                        mn.instructions.set(
                                ind,
                                new FieldInsnNode(Opcodes.GETFIELD, targetClass.name, bufField.name, bufField.desc));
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
