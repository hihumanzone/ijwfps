package com.ijwfps.registry;

/**
 * Continuous five-band risk classification for IJWFPS features (V4 Development Plan Section 6.1).
 */
public enum RiskBand {
    /** Minimal risk, small surgical local optimization. */
    R1,
    /** Slightly-below-moderate risk: compact data structures, localized caches, seam cleanups. */
    R2,
    /** Medium scope / moderate risk: multi-class subsystem tuning, bounded caches with epochs. */
    R3,
    /** Moderately risky structural change: cross-subsystem layout, staging, or concurrency. */
    R4,
    /** High-ambition architectural redesign requiring mandatory circuit-breaker fallback. */
    R5
}
