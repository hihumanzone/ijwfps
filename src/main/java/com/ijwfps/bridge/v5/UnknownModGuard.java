package com.ijwfps.bridge.v5;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Dynamic unknown-mod compatibility guards for IJWFPS V5.
 *
 * <p>Provides three complementary defenses against unknown mods that cannot be listed in a static
 * compatibility matrix:
 * <ol>
 *   <li>{@link #detectForeignMergedHandlers}: inspects transformed target classes for Mixin-merged
 *       handler methods injected by mods outside IJWFPS.</li>
 *   <li>{@link #detectForeignFieldWriters}: inspects mod class bytecode for {@code PUTFIELD} writes
 *       to tracked fields so retained-state caches automatically disable themselves when another
 *       mod mutates tracked state directly.</li>
 *   <li>{@link #exactClassAndOverrideGuard}: {@link ClassValue}-cached exact-class &amp; method
 *       override check guaranteeing fast paths fall back cleanly on modded subclasses.</li>
 * </ol>
 */
public final class UnknownModGuard {
    private static final String MIXIN_MERGED_DESC = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    private UnknownModGuard() {}

    /** Describes a foreign Mixin handler discovered inside a transformed target class. */
    public record ForeignHandler(String methodName, String methodDesc, String sourceMixin) {}

    /** Describes a foreign {@code PUTFIELD} instruction mutating a tracked target field. */
    public record ForeignFieldWrite(String writerClass, String writerMethod, String targetOwner, String fieldName) {}

    /**
     * Scans a transformed {@link ClassNode} for Mixin-merged handlers whose {@code mixin} metadata
     * does not start with any allowed prefix (e.g. {@code "com.ijwfps."}).
     */
    public static List<ForeignHandler> detectForeignMergedHandlers(
            ClassNode targetClass, Set<String> allowedMixinPrefixes) {
        List<ForeignHandler> foreign = new ArrayList<>();
        if (targetClass == null || targetClass.methods == null) {
            return foreign;
        }
        for (MethodNode mn : targetClass.methods) {
            String mixinOwner = extractMixinMergedSource(mn);
            if (mixinOwner == null) {
                continue;
            }
            if (!matchesAnyPrefix(mixinOwner, allowedMixinPrefixes)) {
                foreign.add(new ForeignHandler(mn.name, mn.desc, mixinOwner));
            }
        }
        return foreign;
    }

    private static String extractMixinMergedSource(MethodNode mn) {
        String found = findMixinMergedInList(mn.visibleAnnotations);
        if (found != null) {
            return found;
        }
        return findMixinMergedInList(mn.invisibleAnnotations);
    }

    private static String findMixinMergedInList(List<AnnotationNode> annotations) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode an : annotations) {
            if (!MIXIN_MERGED_DESC.equals(an.desc) || an.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < an.values.size(); i += 2) {
                if ("mixin".equals(an.values.get(i)) && an.values.get(i + 1) instanceof String s) {
                    return s;
                }
            }
            return "<unknown-mixin>";
        }
        return null;
    }

    /**
     * Scans bytecode of candidate mod classes for {@code PUTFIELD} instructions mutating any of
     * {@code trackedFields} on {@code targetOwnerInternal} (internal slash form, e.g.
     * {@code "net/minecraft/world/entity/Entity"}).
     */
    public static List<ForeignFieldWrite> detectForeignFieldWriters(
            Iterable<byte[]> classBytecodes,
            String targetOwnerInternal,
            Set<String> trackedFields,
            Set<String> allowedWriterPrefixes) {
        List<ForeignFieldWrite> writes = new ArrayList<>();
        if (classBytecodes == null || targetOwnerInternal == null || trackedFields == null || trackedFields.isEmpty()) {
            return writes;
        }
        for (byte[] bytes : classBytecodes) {
            if (bytes == null || bytes.length == 0) {
                continue;
            }
            ClassNode cn = new ClassNode();
            new ClassReader(bytes).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (targetOwnerInternal.equals(cn.name)
                    || matchesAnyPrefix(cn.name, allowedWriterPrefixes)
                    || matchesAnyPrefix(cn.name.replace('/', '.'), allowedWriterPrefixes)) {
                continue;
            }
            if (cn.methods == null) {
                continue;
            }
            for (MethodNode mn : cn.methods) {
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn.getOpcode() == Opcodes.PUTFIELD && insn instanceof FieldInsnNode fin) {
                        if (targetOwnerInternal.equals(fin.owner) && trackedFields.contains(fin.name)) {
                            writes.add(new ForeignFieldWrite(cn.name, mn.name, fin.owner, fin.name));
                        }
                    }
                }
            }
        }
        return writes;
    }

    /**
     * Strict exact-class identity check (preferred over {@code instanceof} for fast paths that
     * bypass virtual dispatch).
     */
    public static boolean isExactClass(Object instance, Class<?> expectedExactClass) {
        return instance != null && instance.getClass() == expectedExactClass;
    }

    /**
     * Builds a {@link ClassValue}-cached predicate returning {@code true} iff a runtime class
     * inherits {@code methodName(paramTypes)} unmodified from {@code declaringBaseClass} (i.e., no
     * subclass has overridden it).
     */
    public static ClassValue<Boolean> nonOverriddenMethodGuard(
            Class<?> declaringBaseClass, String methodName, Class<?>... paramTypes) {
        final Class<?>[] paramsCopy = paramTypes.clone();
        return new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                if (!declaringBaseClass.isAssignableFrom(type)) {
                    return Boolean.FALSE;
                }
                if (type == declaringBaseClass) {
                    return Boolean.TRUE;
                }
                Class<?> cur = type;
                while (cur != null && cur != declaringBaseClass) {
                    try {
                        Method declared = cur.getDeclaredMethod(methodName, paramsCopy);
                        if (!declared.isBridge() && !declared.isSynthetic()) {
                            return Boolean.FALSE;
                        }
                    } catch (NoSuchMethodException ignored) {
                        // Not overridden on this subclass; walk up toward declaringBaseClass.
                    }
                    cur = cur.getSuperclass();
                }
                return Boolean.TRUE;
            }
        };
    }

    /** Summarizes foreign writes grouped by field name for diagnostic logging. */
    public static Map<String, Set<String>> groupWritersByField(List<ForeignFieldWrite> writes) {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        for (ForeignFieldWrite w : writes) {
            map.computeIfAbsent(w.fieldName(), k -> new LinkedHashSet<>())
                    .add(w.writerClass() + "::" + w.writerMethod());
        }
        return map;
    }

    private static boolean matchesAnyPrefix(String value, Set<String> prefixes) {
        if (value == null || prefixes == null) {
            return false;
        }
        for (String p : prefixes) {
            if (value.startsWith(p)) {
                return true;
            }
        }
        return false;
    }
}
