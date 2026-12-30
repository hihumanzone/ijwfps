package com.ijwfps.bridge.v5;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Zero-warning Windows thread Quality-of-Service (QoS) adapter using LWJGL's existing native
 * {@code kernel32} loader ({@code SetThreadInformation(ThreadPowerThrottling)}) (V5-RFC-001).
 *
 * <p>Safety guarantees:
 * <ul>
 *   <li>Strictly Windows-only; deterministic no-op on Linux, macOS, and headless CI without
 *       LWJGL natives.</li>
 *   <li>MUST be invoked on the target thread itself ({@code GetCurrentThread()} pseudo-handle).</li>
 *   <li>Protected by a {@link SwitchPointCircuitBreaker}: any native resolution or invocation
 *       failure trips the breaker once and degrades silently to pure Java thread priorities.</li>
 * </ul>
 */
public final class WindowsThreadQoS {
    private static final Logger LOGGER = LoggerFactory.getLogger("IJWFPS");

    // Win32 THREAD_INFORMATION_CLASS::ThreadPowerThrottling = 3 (0=MemoryPriority, 1=AbsoluteCpuPriority,
    // 2=DynamicCodePolicy, 3=PowerThrottling)
    private static final int THREAD_POWER_THROTTLING = 3;
    private static final int THREAD_POWER_THROTTLING_CURRENT_VERSION = 1;
    private static final int THREAD_POWER_THROTTLING_EXECUTION_SPEED = 0x1;
    private static final int STRUCT_SIZE_BYTES = 12;

    private static final SwitchPointCircuitBreaker BREAKER = new SwitchPointCircuitBreaker("threading.windows_qos");
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final AtomicBoolean LOGGED_ACTIVE = new AtomicBoolean(false);

    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    // Held open for JVM lifetime (kernel32 is permanently loaded in every Win32 process).
    @SuppressWarnings("unused")
    private static volatile SharedLibrary kernel32;

    private static volatile long getCurrentThreadAddr;
    private static volatile long setThreadInformationAddr;

    private WindowsThreadQoS() {}

    /**
     * Opts the calling thread (Render thread) OUT of Windows power throttling / EcoQoS
     * ({@code ControlMask = EXECUTION_SPEED, StateMask = 0}).
     */
    public static boolean optOutPowerThrottlingForCurrentThread() {
        return setPowerThrottlingForCurrentThread(false);
    }

    /**
     * Opts the calling background worker thread INTO Windows EcoQoS
     * ({@code ControlMask = EXECUTION_SPEED, StateMask = EXECUTION_SPEED}).
     */
    public static boolean enableEcoQoSForCurrentThread() {
        return setPowerThrottlingForCurrentThread(true);
    }

    public static boolean setPowerThrottlingForCurrentThread(boolean enableEcoQoS) {
        if (!IS_WINDOWS || BREAKER.isTripped()) {
            return false;
        }
        ensureInitialized();
        long getCur = getCurrentThreadAddr;
        long setInfo = setThreadInformationAddr;
        if (getCur == 0L || setInfo == 0L || BREAKER.isTripped()) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long structAddr = stack.nmalloc(4, STRUCT_SIZE_BYTES);
            MemoryUtil.memPutInt(structAddr, THREAD_POWER_THROTTLING_CURRENT_VERSION);
            MemoryUtil.memPutInt(structAddr + 4L, THREAD_POWER_THROTTLING_EXECUTION_SPEED);
            MemoryUtil.memPutInt(structAddr + 8L, enableEcoQoS ? THREAD_POWER_THROTTLING_EXECUTION_SPEED : 0);

            long hCurrentThread = JNI.callP(getCur);
            int ok = JNI.callPPI(hCurrentThread, THREAD_POWER_THROTTLING, structAddr, STRUCT_SIZE_BYTES, setInfo);
            if (ok != 0 && LOGGED_ACTIVE.compareAndSet(false, true)) {
                LOGGER.info("[IJWFPS] Windows ThreadPowerThrottling QoS active (Render=HighQoS, Workers=EcoQoS)");
            }
            return ok != 0;
        } catch (Throwable t) {
            BREAKER.trip("SetThreadInformation failed: " + t.getClass().getSimpleName());
            return false;
        }
    }

    private static void ensureInitialized() {
        if (INITIALIZED.get()) {
            return;
        }
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        try {
            SharedLibrary lib = APIUtil.apiCreateLibrary("kernel32");
            long getCur = lib.getFunctionAddress("GetCurrentThread");
            long setInfo = lib.getFunctionAddress("SetThreadInformation");
            if (getCur == 0L || setInfo == 0L) {
                BREAKER.trip("kernel32 missing GetCurrentThread or SetThreadInformation");
                return;
            }
            kernel32 = lib;
            getCurrentThreadAddr = getCur;
            setThreadInformationAddr = setInfo;
        } catch (Throwable t) {
            BREAKER.trip("kernel32 load unavailable: " + t.getClass().getSimpleName());
        }
    }

    public static boolean isAvailable() {
        if (!IS_WINDOWS || BREAKER.isTripped()) {
            return false;
        }
        ensureInitialized();
        return getCurrentThreadAddr != 0L && setThreadInformationAddr != 0L && !BREAKER.isTripped();
    }
}
