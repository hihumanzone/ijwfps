package com.ijwfps.bridge.v5;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic, capability-only runtime hardware and JVM profile for IJWFPS V5.
 *
 * <p>Strictly prohibited from using startup timing probes or wall-clock heuristics: every
 * classification derives solely from deterministic JVM, OS, and RenderPearl {@code DeviceInfo}
 * capability queries so behavior is reproducible and every branch is testable in CI.
 */
public final class HardwareProfile {
    public enum GcKind {
        ZGC,
        G1,
        SHENANDOAH,
        PARALLEL,
        SERIAL,
        UNKNOWN
    }

    public enum BackendKind {
        VULKAN,
        OPENGL,
        UNKNOWN
    }

    public enum GpuClass {
        INTEGRATED,
        DISCRETE,
        VIRTUAL_OR_CPU,
        UNKNOWN
    }

    public enum MemoryTier {
        /** {@code <= 2.5 GiB} max heap (e.g. 8 GiB machine with 25% Mojang cap). */
        CONSTRAINED_2G,
        /** {@code <= 4.5 GiB} max heap (standard 4 GiB default). */
        STANDARD_4G,
        /** {@code > 4.5 GiB} max heap. */
        LARGE_HEAP
    }

    private final int availableProcessors;
    private final long maxHeapBytes;
    private final GcKind gcKind;
    private final boolean compactObjectHeaders;
    private final BackendKind backendKind;
    private final GpuClass gpuClass;
    private final String gpuName;
    private final String vendorName;
    private final String driverInfo;
    private final Set<String> extensions;

    public HardwareProfile(
            int availableProcessors,
            long maxHeapBytes,
            GcKind gcKind,
            boolean compactObjectHeaders,
            BackendKind backendKind,
            GpuClass gpuClass,
            String gpuName,
            String vendorName,
            String driverInfo,
            Set<String> extensions) {
        this.availableProcessors = Math.max(1, availableProcessors);
        this.maxHeapBytes = Math.max(0L, maxHeapBytes);
        this.gcKind = Objects.requireNonNull(gcKind, "gcKind");
        this.compactObjectHeaders = compactObjectHeaders;
        this.backendKind = Objects.requireNonNull(backendKind, "backendKind");
        this.gpuClass = Objects.requireNonNull(gpuClass, "gpuClass");
        this.gpuName = gpuName == null ? "unknown" : gpuName;
        this.vendorName = vendorName == null ? "unknown" : vendorName;
        this.driverInfo = driverInfo == null ? "unknown" : driverInfo;
        this.extensions = extensions == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(extensions));
    }

    /** Captures the JVM-only slice deterministically before any graphics device is created. */
    public static HardwareProfile probeJvmOnly() {
        int procs = Runtime.getRuntime().availableProcessors();
        long maxHeap = Runtime.getRuntime().maxMemory();
        GcKind gc = detectGc(ManagementFactory.getGarbageCollectorMXBeans());
        boolean compact =
                detectCompactObjectHeaders(ManagementFactory.getRuntimeMXBean().getInputArguments());
        return new HardwareProfile(
                procs,
                maxHeap,
                gc,
                compact,
                BackendKind.UNKNOWN,
                GpuClass.UNKNOWN,
                "uninitialized",
                "unknown",
                "unknown",
                Set.of());
    }

    /** Returns an enriched copy once RenderPearl {@code DeviceInfo} capabilities are known. */
    public HardwareProfile withGraphicsCapabilities(
            String backendName,
            String deviceTypeName,
            String gpuName,
            String vendorName,
            String driverInfo,
            Set<String> underlyingExtensions) {
        return new HardwareProfile(
                this.availableProcessors,
                this.maxHeapBytes,
                this.gcKind,
                this.compactObjectHeaders,
                parseBackend(backendName),
                parseGpuClass(deviceTypeName),
                gpuName,
                vendorName,
                driverInfo,
                underlyingExtensions);
    }

    public static GcKind detectGc(List<GarbageCollectorMXBean> beans) {
        if (beans == null || beans.isEmpty()) {
            return GcKind.UNKNOWN;
        }
        for (GarbageCollectorMXBean bean : beans) {
            String name = bean.getName();
            if (name == null) {
                continue;
            }
            String low = name.toLowerCase(Locale.ROOT);
            if (low.contains("zgc")) {
                return GcKind.ZGC;
            }
            if (low.contains("g1")) {
                return GcKind.G1;
            }
            if (low.contains("shenandoah")) {
                return GcKind.SHENANDOAH;
            }
            if (low.contains("ps ") || low.contains("parallel")) {
                return GcKind.PARALLEL;
            }
            if (low.contains("copy") || low.contains("marksweepcompact")) {
                return GcKind.SERIAL;
            }
        }
        return GcKind.UNKNOWN;
    }

    public static boolean detectCompactObjectHeaders(List<String> inputArgs) {
        if (inputArgs == null) {
            return false;
        }
        boolean enabled = false;
        for (String arg : inputArgs) {
            if ("-XX:+UseCompactObjectHeaders".equals(arg)) {
                enabled = true;
            } else if ("-XX:-UseCompactObjectHeaders".equals(arg)) {
                enabled = false;
            }
        }
        return enabled;
    }

    public static BackendKind parseBackend(String backendName) {
        if (backendName == null) {
            return BackendKind.UNKNOWN;
        }
        String low = backendName.toLowerCase(Locale.ROOT);
        if (low.contains("vulkan")) {
            return BackendKind.VULKAN;
        }
        if (low.contains("opengl") || low.equals("gl")) {
            return BackendKind.OPENGL;
        }
        return BackendKind.UNKNOWN;
    }

    public static GpuClass parseGpuClass(String deviceTypeName) {
        if (deviceTypeName == null) {
            return GpuClass.UNKNOWN;
        }
        String up = deviceTypeName.toUpperCase(Locale.ROOT);
        if (up.contains("INTEGRATED")) {
            return GpuClass.INTEGRATED;
        }
        if (up.contains("DISCRETE")) {
            return GpuClass.DISCRETE;
        }
        if (up.contains("VIRTUAL") || up.contains("CPU")) {
            return GpuClass.VIRTUAL_OR_CPU;
        }
        return GpuClass.UNKNOWN;
    }

    public int availableProcessors() {
        return availableProcessors;
    }

    public long maxHeapBytes() {
        return maxHeapBytes;
    }

    public GcKind gcKind() {
        return gcKind;
    }

    public boolean compactObjectHeaders() {
        return compactObjectHeaders;
    }

    public BackendKind backendKind() {
        return backendKind;
    }

    public GpuClass gpuClass() {
        return gpuClass;
    }

    public String gpuName() {
        return gpuName;
    }

    public String vendorName() {
        return vendorName;
    }

    public String driverInfo() {
        return driverInfo;
    }

    public Set<String> extensions() {
        return extensions;
    }

    public boolean hasExtension(String extensionName) {
        return extensionName != null && extensions.contains(extensionName);
    }

    public boolean isLowCoreCount() {
        return availableProcessors <= 4;
    }

    public boolean isIntegratedGpu() {
        return gpuClass == GpuClass.INTEGRATED;
    }

    public boolean isVulkan() {
        return backendKind == BackendKind.VULKAN;
    }

    public boolean isZgc() {
        return gcKind == GcKind.ZGC;
    }

    public MemoryTier memoryTier() {
        long mib = maxHeapBytes / (1024L * 1024L);
        if (mib <= 2560L) {
            return MemoryTier.CONSTRAINED_2G;
        }
        if (mib <= 4608L) {
            return MemoryTier.STANDARD_4G;
        }
        return MemoryTier.LARGE_HEAP;
    }

    public String summaryLine() {
        long maxMiB = maxHeapBytes / (1024L * 1024L);
        return String.format(
                Locale.ROOT,
                "cpus=%d maxHeapMiB=%d memTier=%s gc=%s compactHeaders=%s backend=%s gpuClass=%s gpu=%s driver=%s exts=%d",
                availableProcessors,
                maxMiB,
                memoryTier(),
                gcKind,
                compactObjectHeaders,
                backendKind,
                gpuClass,
                gpuName,
                driverInfo,
                extensions.size());
    }
}
