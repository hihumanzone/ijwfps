package com.ijwfps.mixin.d2_loop.core_priority_arbiter;

import com.ijwfps.bridge.v5.WindowsThreadQoS;
import com.ijwfps.core.v5.ThreadBudgetPolicy;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.ThreadFactory;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lowers {@code Util.BACKGROUND_EXECUTOR} and {@code Util.IO_POOL} worker priorities (and applies
 * Windows EcoQoS inside IO workers) so background worldgen and disk I/O do not preempt the Render
 * thread on constrained CPUs (V5-RFC-001).
 */
@Mixin(Util.class)
public abstract class UtilExecutorPriorityMixin {
    @Redirect(
            method = "makeExecutor",
            at =
                    @At(
                            value = "NEW",
                            target =
                                    "(ILjava/util/concurrent/ForkJoinPool$ForkJoinWorkerThreadFactory;Ljava/lang/Thread$UncaughtExceptionHandler;Z)Ljava/util/concurrent/ForkJoinPool;"))
    private static ForkJoinPool ijwfps$lowerBackgroundWorkerPriority(
            int parallelism,
            ForkJoinPool.ForkJoinWorkerThreadFactory factory,
            Thread.UncaughtExceptionHandler handler,
            boolean asyncMode) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            return new ForkJoinPool(parallelism, factory, handler, asyncMode);
        }
        int workerPriority = ThreadBudgetPolicy.backgroundWorkerPriority(cpus);
        ForkJoinPool.ForkJoinWorkerThreadFactory wrapped = pool -> {
            ForkJoinWorkerThread t = factory.newThread(pool);
            t.setPriority(workerPriority);
            return t;
        };
        return new ForkJoinPool(parallelism, wrapped, handler, asyncMode);
    }

    @ModifyArg(
            method = "makeIoExecutor",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/util/concurrent/Executors;newCachedThreadPool(Ljava/util/concurrent/ThreadFactory;)Ljava/util/concurrent/ExecutorService;"),
            index = 0)
    private static ThreadFactory ijwfps$lowerIoWorkerPriority(ThreadFactory orig) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            return orig;
        }
        int workerPriority = ThreadBudgetPolicy.backgroundWorkerPriority(cpus);
        boolean eco = ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(cpus);
        return runnable -> {
            Runnable task = eco
                    ? () -> {
                        WindowsThreadQoS.enableEcoQoSForCurrentThread();
                        runnable.run();
                    }
                    : runnable;
            Thread t = orig.newThread(task);
            t.setPriority(workerPriority);
            return t;
        };
    }
}
