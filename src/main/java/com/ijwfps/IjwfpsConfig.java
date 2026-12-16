package com.ijwfps;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runtime feature gate and compatibility registry for IJWFPS.
 * Zero configuration files are required; individual modules can optionally be disabled via
 * {@code -Dijwfps.disable.<module>=true} for A/B bisecting and compatibility verification.
 */
public final class IjwfpsConfig {
    public static final String MOD_ID = "ijwfps";
    public static final Logger LOGGER = LoggerFactory.getLogger("IJWFPS");

    public static final boolean IRIS_LOADED;
    public static final boolean SODIUM_LOADED;
    public static final boolean IMMEDIATELY_FAST_LOADED;
    public static final boolean LITHIUM_LOADED;
    public static final boolean MORE_CULLING_LOADED;
    public static final boolean IXERIS_LOADED;
    public static final boolean ENTITY_CULLING_LOADED;
    public static final boolean BAD_OPTIMIZATIONS_LOADED;
    public static final boolean SODIUM_EXTRA_LOADED;
    public static final boolean SCALABLE_LUX_LOADED;
    public static final boolean BBE_LOADED;
    public static final boolean KRYPTON_LOADED;

    public static final boolean VULKAN_CHECKPOINTS_ENABLED = Boolean.getBoolean("ijwfps.vulkanCheckpoints");
    public static final boolean CONSERVATIVE_BARRIERS = Boolean.getBoolean("ijwfps.conservativeBarriers");

    private static final Set<String> DISABLED_MODULES = ConcurrentHashMap.newKeySet();

    static {
        FabricLoader loader = FabricLoader.getInstance();
        IRIS_LOADED = loader.isModLoaded("iris");
        SODIUM_LOADED = loader.isModLoaded("sodium");
        IMMEDIATELY_FAST_LOADED = loader.isModLoaded("immediatelyfast");
        LITHIUM_LOADED = loader.isModLoaded("lithium");
        MORE_CULLING_LOADED = loader.isModLoaded("moreculling");
        IXERIS_LOADED = loader.isModLoaded("ixeris");
        ENTITY_CULLING_LOADED = loader.isModLoaded("entityculling");
        BAD_OPTIMIZATIONS_LOADED = loader.isModLoaded("badoptimizations");
        SODIUM_EXTRA_LOADED = loader.isModLoaded("sodium-extra");
        SCALABLE_LUX_LOADED = loader.isModLoaded("scalablelux") || loader.isModLoaded("starlight");
        BBE_LOADED = loader.isModLoaded("betterblockentities");
        KRYPTON_LOADED = loader.isModLoaded("krypton");
    }

    private IjwfpsConfig() {}

    /**
     * Checks whether a given optimization module/mixin is enabled.
     * Supports disabling either an entire package prefix (e.g. {@code vulkan}, {@code lighting},
     * {@code compat.lithium}) or a specific simple mixin class name.
     */
    public static boolean isModuleEnabled(String category, String simpleName) {
        return isModuleEnabled(category, category, simpleName);
    }

    /**
     * Checks whether a given mixin is enabled across its top-level category, sub-category path
     * (e.g. {@code compat.sodium}), and simple class name.
     */
    public static boolean isModuleEnabled(String category, String subCategory, String simpleName) {
        if (Boolean.getBoolean("ijwfps.disableAll")) {
            return false;
        }
        if (Boolean.getBoolean("ijwfps.disable." + category)
                || (subCategory != null && !subCategory.isEmpty() && Boolean.getBoolean("ijwfps.disable." + subCategory))
                || Boolean.getBoolean("ijwfps.disable." + simpleName)) {
            DISABLED_MODULES.add(category + "." + simpleName);
            return false;
        }
        if ("lighting".equals(category) && SCALABLE_LUX_LOADED) {
            DISABLED_MODULES.add(category + "." + simpleName);
            return false;
        }
        return true;
    }

    /**
     * Checks an explicit runtime feature toggle controlled by {@code -Dijwfps.disable.<feature>=true}.
     */
    public static boolean isFeatureEnabled(String feature) {
        return !Boolean.getBoolean("ijwfps.disableAll") && !Boolean.getBoolean("ijwfps.disable." + feature);
    }

    public static Set<String> getDisabledModules() {
        return Collections.unmodifiableSet(DISABLED_MODULES);
    }
}
