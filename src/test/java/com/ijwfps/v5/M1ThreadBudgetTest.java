package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.bridge.v5.WindowsThreadQoS;
import com.ijwfps.core.v5.ThreadBudgetPolicy;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.util.Locale;
import java.util.Map;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

/**
 * S0 offline unit & property-based verification for Milestone M1 ({@code V5-RFC-001} &
 * {@code V5-RFC-002}): priority hierarchy invariants, low-core pacing bounds, Windows EcoQoS
 * adapter round-trip, and FeatureRegistry resolution on Vanilla vs Modded stacks.
 */
final class M1ThreadBudgetTest {

    @Property
    void strictPriorityHierarchyNeverInverts(@ForAll @IntRange(min = 1, max = 64) int cpus) {
        int render = ThreadBudgetPolicy.renderThreadPriority(cpus);
        int server = ThreadBudgetPolicy.serverThreadPriority(cpus);
        int asyncCull = ThreadBudgetPolicy.asyncCullThreadPriority(cpus);
        int worker = ThreadBudgetPolicy.backgroundWorkerPriority(cpus);

        assertEquals(Thread.MAX_PRIORITY, render, "Render thread must always hold MAX_PRIORITY");
        assertTrue(render > server, "Render must outrank Server on " + cpus + " CPUs");
        assertTrue(server > asyncCull, "Server must outrank AsyncCull on " + cpus + " CPUs");
        if (ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            assertTrue(
                    asyncCull > worker,
                    "AsyncCull must strictly outrank Background Workers to prevent priority inversion on " + cpus
                            + " CPUs");
        } else {
            assertEquals(Thread.NORM_PRIORITY, worker, "High-core systems must preserve vanilla worker priority");
            assertEquals(Thread.NORM_PRIORITY, asyncCull, "High-core systems must preserve vanilla cull priority");
            assertFalse(ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(cpus));
        }
        assertTrue(worker >= Thread.MIN_PRIORITY && worker <= Thread.NORM_PRIORITY);
    }

    @Test
    void lowCorePolicyAppliesExpectedCapsOn4CoreSystems() {
        assertTrue(ThreadBudgetPolicy.isLowCoreSystem(4));
        assertFalse(ThreadBudgetPolicy.isLowCoreSystem(8));
        assertTrue(ThreadBudgetPolicy.shouldArbitrateSystem(4));
        assertTrue(ThreadBudgetPolicy.shouldArbitrateSystem(8));
        assertFalse(ThreadBudgetPolicy.shouldArbitrateSystem(12));
        assertFalse(ThreadBudgetPolicy.shouldArbitrateSystem(20));
        assertEquals(10, ThreadBudgetPolicy.renderThreadPriority(4));
        assertEquals(6, ThreadBudgetPolicy.serverThreadPriority(4));
        assertEquals(3, ThreadBudgetPolicy.asyncCullThreadPriority(4));
        assertEquals(1, ThreadBudgetPolicy.backgroundWorkerPriority(4));
        assertEquals(5, ThreadBudgetPolicy.backgroundWorkerPriority(20));
        assertTrue(ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(4));
        assertTrue(ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(8));
        assertFalse(ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(16));

        assertEquals(40L, ThreadBudgetPolicy.entityCullSleepDelayMs(4, 10L, false));
        assertEquals(60L, ThreadBudgetPolicy.entityCullSleepDelayMs(4, 60L, false));
        assertEquals(10L, ThreadBudgetPolicy.entityCullSleepDelayMs(4, 10L, true));
        assertEquals(10L, ThreadBudgetPolicy.entityCullSleepDelayMs(16, 10L, false));

        // Chunk crossing must never skip extractEntityData; stationary skips 2 of 3
        assertFalse(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(4, false, 1));
        assertFalse(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(4, true, 0));
        assertTrue(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(4, true, 1));
        assertTrue(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(4, true, 2));
        assertFalse(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(4, true, 3));
        assertFalse(ThreadBudgetPolicy.shouldSkipStationaryEntityExtract(16, true, 1));
    }

    @Test
    void windowsThreadQoSRoundTripIsSafe() {
        boolean isWin =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        // Verify opting out and opting in never throw; on Windows with LWJGL natives loaded it succeeds.
        boolean optOut = WindowsThreadQoS.optOutPowerThrottlingForCurrentThread();
        if (isWin && WindowsThreadQoS.isAvailable()) {
            assertTrue(optOut, "SetThreadInformation(StateMask=0) should succeed on Windows");
            // Test EcoQoS on a short-lived worker thread so we never throttle the JUnit runner thread
            boolean[] workerOk = new boolean[1];
            Thread worker = new Thread(() -> workerOk[0] = WindowsThreadQoS.enableEcoQoSForCurrentThread());
            worker.start();
            try {
                worker.join(3000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            assertTrue(workerOk[0], "SetThreadInformation(EcoQoS=1) should succeed on Windows worker thread");
        } else if (!isWin) {
            assertFalse(optOut);
        }
    }

    @Test
    void m1FeaturesResolveCleanlyOnVanillaAndModdedStacks() {
        ModEnvironment vanilla = ModEnvironment.ofVersions(Map.of());
        FeatureResolver.ResolutionResult vanRes = FeatureResolver.resolve(
                FeatureRegistry.all(), vanilla, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(vanRes.isFeatureEnabled("threading.core_priority_arbiter"));
        assertFalse(vanRes.isFeatureEnabled("threading.sodium_worker_arbiter"));
        assertFalse(vanRes.isFeatureEnabled("threading.entityculling_arbiter"));

        ModEnvironment modded = ModEnvironment.ofVersions(Map.of("sodium", "0.9.4+mc26.4", "entityculling", "1.12.3"));
        FeatureResolver.ResolutionResult modRes = FeatureResolver.resolve(
                FeatureRegistry.all(), modded, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(modRes.isFeatureEnabled("threading.core_priority_arbiter"));
        assertTrue(modRes.isFeatureEnabled("threading.sodium_worker_arbiter"));
        assertTrue(modRes.isFeatureEnabled("threading.entityculling_arbiter"));
    }
}
