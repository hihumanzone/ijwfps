package com.ijwfps;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Zero-configuration mod-presence compatibility registry for IJWFPS.
 */
public final class IjwfpsConfig {
    public static final String MOD_ID = "ijwfps";
    public static final Logger LOGGER = LoggerFactory.getLogger("IJWFPS");

    public static final boolean IRIS_LOADED;
    public static final boolean SODIUM_LOADED;
    public static final boolean LITHIUM_LOADED;
    public static final boolean MORE_CULLING_LOADED;

    static {
        FabricLoader loader = FabricLoader.getInstance();
        IRIS_LOADED = loader.isModLoaded("iris");
        SODIUM_LOADED = loader.isModLoaded("sodium");
        LITHIUM_LOADED = loader.isModLoaded("lithium");
        MORE_CULLING_LOADED = loader.isModLoaded("moreculling");
    }

    private IjwfpsConfig() {}
}
