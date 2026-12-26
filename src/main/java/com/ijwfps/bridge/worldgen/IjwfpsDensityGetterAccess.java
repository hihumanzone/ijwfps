package com.ijwfps.bridge.worldgen;

/**
 * Bridge on {@code MaterialRuleContext$PrefillableDensityGetter} for lazy ore-vein short-circuiting
 * and on-demand prefilling (RFC-034).
 */
public interface IjwfpsDensityGetterAccess {
    boolean ijwfps$hasAnyPositivePrefilled();

    void ijwfps$ensurePrefilled();
}
