package com.ijwfps.v5.parity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Core V5 Parity Oracles implementing {@code docs/v5_study/V5_PARITY_SPEC.md}:
 * <ul>
 *   <li><b>ParanoidDirtyHashOracle:</b> catches any stale cache entry where any tracked or hidden
 *       input changed without bumping the invalidation epoch.</li>
 *   <li><b>ObjectIdPopInOracle:</b> proves zero culling pop-in by verifying every object ID visible
 *       with culling OFF was submitted with culling ON.</li>
 *   <li><b>PixelExactOracle:</b> enforces strict Class-C pixel-exact equality on the same GPU and
 *       driver (refusing to waive 1-pixel errors via perceptual thresholds).</li>
 *   <li><b>AudioDeliveryOracle:</b> enforces 100% requested-vs-AL_PLAYING delivery parity.</li>
 * </ul>
 */
public final class ParityOracles {
    private ParityOracles() {}

    /** Tracks all explicit and hidden inputs feeding a retained-geometry cache entry. */
    public record RetainedInputSnapshot(
            String contentHash,
            float partialTick,
            int lightmapEpoch,
            int spriteAnimationFrame,
            long glintTimeMs,
            boolean containsObfuscatedText,
            int guiScale,
            String languageCode,
            int resourceReloadEpoch) {}

    public static final class ParanoidDirtyHashOracle {
        private final Map<String, Long> lastEpochByKey = new LinkedHashMap<>();
        private final Map<String, RetainedInputSnapshot> lastInputsByKey = new LinkedHashMap<>();

        /**
         * Asserts that whenever any explicit or hidden input changes for {@code cacheKey}, the
         * cache's invalidation {@code epoch} MUST also have changed. Returns {@code null} on pass,
         * or a detailed violation message on stale dirty-flag failure.
         */
        public String verify(String cacheKey, long epoch, RetainedInputSnapshot currentInputs) {
            Long prevEpoch = lastEpochByKey.get(cacheKey);
            RetainedInputSnapshot prevInputs = lastInputsByKey.get(cacheKey);
            lastEpochByKey.put(cacheKey, epoch);
            lastInputsByKey.put(cacheKey, currentInputs);
            if (prevEpoch != null && prevEpoch == epoch && !Objects.equals(prevInputs, currentInputs)) {
                return "STALE_DIRTY_FLAG key=" + cacheKey + " epoch=" + epoch + " prev=" + prevInputs + " curr="
                        + currentInputs;
            }
            return null;
        }
    }

    public record PopInResult(boolean passed, Set<Integer> missingVisibleIds) {}

    /** Verifies every object ID visible in the un-culled reference frame was submitted by culling. */
    public static PopInResult verifyNoPopIn(Set<Integer> visibleWithoutCulling, Set<Integer> submittedWithCulling) {
        Set<Integer> missing = new LinkedHashSet<>();
        for (Integer id : visibleWithoutCulling) {
            if (!submittedWithCulling.contains(id)) {
                missing.add(id);
            }
        }
        return new PopInResult(missing.isEmpty(), missing);
    }

    public record PixelDiffResult(boolean exactMatch, int maxChannelDiff, int differingPixels, double meanAbsDiff) {}

    /** Strict Class-C pixel-exact comparison over interleaved RGB bytes ({@code width * height * 3}). */
    public static PixelDiffResult comparePixelsExact(byte[] refRgb, byte[] candRgb) {
        if (refRgb.length != candRgb.length || (refRgb.length % 3) != 0) {
            throw new IllegalArgumentException(
                    "RGB buffer length mismatch: " + refRgb.length + " vs " + candRgb.length);
        }
        int maxDiff = 0;
        int diffPixels = 0;
        long sumAbs = 0L;
        for (int i = 0; i < refRgb.length; i += 3) {
            int dr = Math.abs((refRgb[i] & 0xFF) - (candRgb[i] & 0xFF));
            int dg = Math.abs((refRgb[i + 1] & 0xFF) - (candRgb[i + 1] & 0xFF));
            int db = Math.abs((refRgb[i + 2] & 0xFF) - (candRgb[i + 2] & 0xFF));
            int pxMax = Math.max(dr, Math.max(dg, db));
            if (pxMax > 0) {
                diffPixels++;
                if (pxMax > maxDiff) {
                    maxDiff = pxMax;
                }
            }
            sumAbs += dr + dg + db;
        }
        double mean = refRgb.length == 0 ? 0.0 : (sumAbs / (double) refRgb.length);
        return new PixelDiffResult(maxDiff == 0 && diffPixels == 0, maxDiff, diffPixels, mean);
    }

    public record AudioEvent(String soundId, boolean started, boolean playingOnChannel, int alBuffer, int alError) {}

    public record AudioOracleResult(boolean passed, String failureReason) {}

    /** Strict Class-A Audio Differential Oracle matching the live V4/V5 sound oracle contract. */
    public static AudioOracleResult verifyAudioDelivery(List<AudioEvent> reference, List<AudioEvent> candidate) {
        Map<String, Integer> refCounts = new LinkedHashMap<>();
        for (AudioEvent e : reference) {
            if (e.started()) {
                refCounts.merge(e.soundId(), 1, Integer::sum);
            }
        }
        Map<String, Integer> candCounts = new LinkedHashMap<>();
        for (AudioEvent e : candidate) {
            if (!e.started()) {
                return new AudioOracleResult(false, "Dropped sound (NOT_STARTED): " + e.soundId());
            }
            if (!e.playingOnChannel()) {
                return new AudioOracleResult(false, "Sound never reached AL_PLAYING: " + e.soundId());
            }
            if (e.alBuffer() == 0) {
                return new AudioOracleResult(false, "Zero-buffer OpenAL play: " + e.soundId());
            }
            if (e.alError() != 0) {
                return new AudioOracleResult(false, "OpenAL error " + e.alError() + " on " + e.soundId());
            }
            candCounts.merge(e.soundId(), 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> req : refCounts.entrySet()) {
            int got = candCounts.getOrDefault(req.getKey(), 0);
            if (got < req.getValue()) {
                return new AudioOracleResult(
                        false,
                        "Missing audio plays for " + req.getKey() + ": expected " + req.getValue() + ", got " + got);
            }
        }
        return new AudioOracleResult(true, "");
    }
}
