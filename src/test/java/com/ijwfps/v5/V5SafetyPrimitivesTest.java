package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.v5.HardwareProfile;
import com.ijwfps.bridge.v5.OnDiskCrashSentinel;
import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import com.ijwfps.bridge.v5.UnknownModGuard;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Unit tests for IJWFPS V5 Layer-2 safety primitives: capability-only {@link HardwareProfile},
 * {@link OnDiskCrashSentinel}, {@link UnknownModGuard}, and {@link SwitchPointCircuitBreaker}.
 */
final class V5SafetyPrimitivesTest {
    @Test
    void hardwareProfileBranchesDeterministicallyOnCapabilities() {
        HardwareProfile tierL = new HardwareProfile(
                4,
                2048L * 1024L * 1024L,
                HardwareProfile.GcKind.ZGC,
                true,
                HardwareProfile.BackendKind.VULKAN,
                HardwareProfile.GpuClass.INTEGRATED,
                "Intel(R) Graphics",
                "Intel",
                "101.8132",
                Set.of("VK_EXT_host_image_copy", "VK_EXT_memory_budget"));
        assertTrue(tierL.isLowCoreCount());
        assertTrue(tierL.isIntegratedGpu());
        assertTrue(tierL.isVulkan());
        assertTrue(tierL.isZgc());
        assertEquals(HardwareProfile.MemoryTier.CONSTRAINED_2G, tierL.memoryTier());
        assertTrue(tierL.hasExtension("VK_EXT_host_image_copy"));
        assertFalse(tierL.hasExtension("VK_KHR_dynamic_rendering"));

        HardwareProfile openGlFallback =
                tierL.withGraphicsCapabilities("OpenGL", "DISCRETE_GPU", "RTX 5070", "NVIDIA", "621.47", Set.of());
        assertFalse(openGlFallback.isVulkan());
        assertEquals(HardwareProfile.BackendKind.OPENGL, openGlFallback.backendKind());
        assertFalse(openGlFallback.isIntegratedGpu());
        assertTrue(openGlFallback.summaryLine().contains("backend=OPENGL"));
    }

    @Test
    void onDiskCrashSentinelQuarantinesUncleanCrashAndClearsOnCleanShutdown(@TempDir Path tempDir) {
        // Session 1: arm two features; feature A disarms cleanly, feature B simulates native crash
        OnDiskCrashSentinel session1 = new OnDiskCrashSentinel(tempDir, "session-1");
        assertTrue(session1.quarantinedFeatures().isEmpty());
        session1.arm("render.safe_feature");
        session1.arm("vulkan.risky_path");
        session1.disarm("render.safe_feature");
        // Intentionally do NOT call markCleanShutdown() -> simulates native segfault / GPU TDR!

        // Session 2: detects stale sentinel for vulkan.risky_path and quarantines it automatically
        OnDiskCrashSentinel session2 = new OnDiskCrashSentinel(tempDir, "session-2");
        assertFalse(session2.isQuarantined("render.safe_feature"));
        assertTrue(session2.isQuarantined("vulkan.risky_path"));

        // Session 2 arms a healthy feature and exits cleanly
        session2.arm("render.healthy_v5");
        session2.markCleanShutdown();

        // Session 3: healthy_v5 is NOT quarantined, while vulkan.risky_path stays quarantined until cleared
        OnDiskCrashSentinel session3 = new OnDiskCrashSentinel(tempDir, "session-3");
        assertFalse(session3.isQuarantined("render.healthy_v5"));
        assertTrue(session3.isQuarantined("vulkan.risky_path"));

        session3.clearQuarantine("vulkan.risky_path");
        OnDiskCrashSentinel session4 = new OnDiskCrashSentinel(tempDir, "session-4");
        assertFalse(session4.isQuarantined("vulkan.risky_path"));
    }

    static class SampleBase {
        int compute(int x) {
            return x + 1;
        }
    }

    static class NonOverridingSub extends SampleBase {}

    static class OverridingSub extends SampleBase {
        @Override
        int compute(int x) {
            return x * 10;
        }
    }

    @Test
    void unknownModGuardDetectsForeignMergedHandlersFieldWritersAndSubclassOverrides() {
        // 1. Foreign @MixinMerged handler detection
        ClassNode target = new ClassNode();
        target.name = "net/minecraft/world/entity/Entity";

        MethodNode ownHandler = new MethodNode(Opcodes.ACC_PRIVATE, "ijwfps$fast", "()V", null, null);
        AnnotationNode ownAnn = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        ownAnn.values = List.of("mixin", "com.ijwfps.mixin.d6_entities.EntityFastMixin");
        ownHandler.visibleAnnotations = List.of(ownAnn);

        MethodNode foreignHandler = new MethodNode(Opcodes.ACC_PRIVATE, "otherMod$hook", "()V", null, null);
        AnnotationNode foreignAnn = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        foreignAnn.values = List.of("mixin", "com.unknownmod.mixin.EntityHookMixin");
        foreignHandler.visibleAnnotations = List.of(foreignAnn);

        target.methods.add(ownHandler);
        target.methods.add(foreignHandler);

        List<UnknownModGuard.ForeignHandler> handlers =
                UnknownModGuard.detectForeignMergedHandlers(target, Set.of("com.ijwfps."));
        assertEquals(1, handlers.size());
        assertEquals("com.unknownmod.mixin.EntityHookMixin", handlers.getFirst().sourceMixin());

        // 2. Foreign PUTFIELD bytecode scan
        byte[] foreignWriterBytes = synthesizeForeignPutFieldClass(
                "com/unknownmod/Mutator", "net/minecraft/world/entity/Entity", "xRot", "F");
        byte[] ownWriterBytes = synthesizeForeignPutFieldClass(
                "com/ijwfps/internal/OwnHelper", "net/minecraft/world/entity/Entity", "xRot", "F");

        List<UnknownModGuard.ForeignFieldWrite> writes = UnknownModGuard.detectForeignFieldWriters(
                List.of(foreignWriterBytes, ownWriterBytes),
                "net/minecraft/world/entity/Entity",
                Set.of("xRot", "yRot"),
                Set.of("com.ijwfps."));
        assertEquals(1, writes.size());
        assertEquals("com/unknownmod/Mutator", writes.getFirst().writerClass());
        assertEquals("xRot", writes.getFirst().fieldName());

        // 3. Exact-class & ClassValue subclass-override guard
        ClassValue<Boolean> guard = UnknownModGuard.nonOverriddenMethodGuard(SampleBase.class, "compute", int.class);
        SampleBase base = new SampleBase();
        SampleBase safeSub = new NonOverridingSub();
        SampleBase customSub = new OverridingSub();

        assertTrue(UnknownModGuard.isExactClass(base, SampleBase.class));
        assertFalse(UnknownModGuard.isExactClass(safeSub, SampleBase.class));
        assertTrue(guard.get(base.getClass()));
        assertTrue(guard.get(safeSub.getClass()));
        assertFalse(guard.get(customSub.getClass()));
    }

    @Test
    void switchPointCircuitBreakerTripsCleanlyEvenUnderRandomFrameInjection() throws Throwable {
        SwitchPointCircuitBreaker breaker = new SwitchPointCircuitBreaker("v5.test_fast_path");
        MethodHandle fast = MethodHandles.lookup()
                .findStatic(V5SafetyPrimitivesTest.class, "fastAdd", MethodType.methodType(int.class, int.class));
        MethodHandle fallback = MethodHandles.lookup()
                .findStatic(V5SafetyPrimitivesTest.class, "fallbackAdd", MethodType.methodType(int.class, int.class));
        MethodHandle guarded = breaker.guard(fast, fallback);

        assertTrue(breaker.isFastPathActive());
        assertEquals(11, (int) guarded.invokeExact(10));

        // Simulate random-frame CI circuit-breaker trip
        Random rng = new Random(42L);
        int tripFrame = 1 + rng.nextInt(20);
        for (int frame = 0; frame < 30; frame++) {
            if (frame == tripFrame) {
                assertTrue(breaker.trip("ci_random_frame_" + frame));
                assertFalse(breaker.trip("duplicate_trip"));
            }
            int res = (int) guarded.invokeExact(10);
            assertEquals(frame < tripFrame ? 11 : 110, res);
        }
        assertTrue(breaker.isTripped());
        assertFalse(breaker.isFastPathActive());
    }

    private static int fastAdd(int x) {
        return x + 1;
    }

    private static int fallbackAdd(int x) {
        return x + 100;
    }

    private static byte[] synthesizeForeignPutFieldClass(
            String classInternal, String targetOwner, String fieldName, String fieldDesc) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V25, Opcodes.ACC_PUBLIC, classInternal, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "mutate", "(L" + targetOwner + ";F)V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.FLOAD, 1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, targetOwner, fieldName, fieldDesc);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        AnnotationVisitor av = cw.visitAnnotation("Ljava/lang/Deprecated;", true);
        if (av != null) {
            av.visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }
}
