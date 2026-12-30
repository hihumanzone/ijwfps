package com.ijwfps.bridge.v5;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * On-disk crash sentinel for native/GPU-sensitive ({@code R4}/{@code R5}) V5 paths.
 *
 * <p>Java {@code try/catch} circuit breakers cannot intercept native segfaults, Vulkan driver
 * resets, or Windows GPU TDR kills. Before entering a guarded path, IJWFPS arms a sentinel file on
 * disk and clears it on clean shutdown. If the next launch discovers an un-cleared sentinel from a
 * prior run, that feature is automatically quarantined and disabled so the player's game recovers
 * cleanly without manual intervention.
 */
public final class OnDiskCrashSentinel {
    private static final String ACTIVE_SUFFIX = ".active";
    private static final String QUARANTINE_SUFFIX = ".quarantined";

    private final Path sentinelDir;
    private final String sessionToken;
    private final Set<String> quarantinedFeatures;
    private final Set<String> armedInSession = ConcurrentHashMap.newKeySet();

    public OnDiskCrashSentinel(Path sentinelDir, String sessionToken) {
        this.sentinelDir = Objects.requireNonNull(sentinelDir, "sentinelDir");
        this.sessionToken = Objects.requireNonNull(sessionToken, "sessionToken");
        this.quarantinedFeatures = Collections.unmodifiableSet(scanAndQuarantinePreviousCrashes());
    }

    private Set<String> scanAndQuarantinePreviousCrashes() {
        Set<String> found = new LinkedHashSet<>();
        if (!Files.isDirectory(sentinelDir)) {
            return found;
        }
        try (Stream<Path> entries = Files.list(sentinelDir)) {
            for (Path p : entries.toList()) {
                Path fileName = p.getFileName();
                if (fileName == null) {
                    continue;
                }
                String fname = fileName.toString();
                if (fname.endsWith(QUARANTINE_SUFFIX)) {
                    String fid = decodeFeatureId(fname.substring(0, fname.length() - QUARANTINE_SUFFIX.length()));
                    found.add(fid);
                } else if (fname.endsWith(ACTIVE_SUFFIX)) {
                    String fid = decodeFeatureId(fname.substring(0, fname.length() - ACTIVE_SUFFIX.length()));
                    found.add(fid);
                    promoteToQuarantineQuietly(p, fid);
                }
            }
        } catch (IOException ignored) {
            // Fail open on unreadable config dir; never prevent Minecraft from booting.
        }
        return found;
    }

    private void promoteToQuarantineQuietly(Path activeFile, String featureId) {
        try {
            Path qFile = sentinelDir.resolve(encodeFeatureId(featureId) + QUARANTINE_SUFFIX);
            String prior = Files.readString(activeFile, StandardCharsets.UTF_8);
            Files.writeString(
                    qFile,
                    "quarantined_by=" + sessionToken + "\nprior_active=" + prior.trim() + "\n",
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
            Files.deleteIfExists(activeFile);
        } catch (IOException ignored) {
            // Still quarantined in memory for this run.
        }
    }

    /** Returns immutable set of feature IDs quarantined due to an un-cleared prior crash. */
    public Set<String> quarantinedFeatures() {
        return quarantinedFeatures;
    }

    public boolean isQuarantined(String featureId) {
        return featureId != null && quarantinedFeatures.contains(featureId);
    }

    /**
     * Marks a guarded feature active before executing its risky native/GPU path. Idempotent within
     * a session (performs disk I/O only on the first entry).
     */
    public void arm(String featureId) {
        if (featureId == null || featureId.isEmpty() || isQuarantined(featureId)) {
            return;
        }
        if (!armedInSession.add(featureId)) {
            return;
        }
        try {
            Files.createDirectories(sentinelDir);
            Path activeFile = sentinelDir.resolve(encodeFeatureId(featureId) + ACTIVE_SUFFIX);
            Files.writeString(
                    activeFile,
                    "session=" + sessionToken + "\nfeature=" + featureId + "\n",
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ignored) {
            // Never crash gameplay on filesystem write failure.
        }
    }

    /** Clears a single feature sentinel once the guarded path exits safely (or permanently). */
    public void disarm(String featureId) {
        if (featureId == null || !armedInSession.remove(featureId)) {
            return;
        }
        try {
            Files.deleteIfExists(sentinelDir.resolve(encodeFeatureId(featureId) + ACTIVE_SUFFIX));
        } catch (IOException ignored) {
            // Ignore cleanup failure.
        }
    }

    /** Clears all sentinels armed during this session on clean Minecraft shutdown. */
    public void markCleanShutdown() {
        for (String fid : Set.copyOf(armedInSession)) {
            disarm(fid);
        }
    }

    /** Clears a feature's quarantine file (e.g. after a mod version upgrade or explicit reset). */
    public void clearQuarantine(String featureId) {
        if (featureId == null) {
            return;
        }
        try {
            Files.deleteIfExists(sentinelDir.resolve(encodeFeatureId(featureId) + QUARANTINE_SUFFIX));
        } catch (IOException ignored) {
            // Ignore cleanup failure.
        }
    }

    private static String encodeFeatureId(String featureId) {
        return featureId.replace('/', '-').replace('\\', '-').replace(':', '-');
    }

    private static String decodeFeatureId(String encoded) {
        return encoded;
    }
}
