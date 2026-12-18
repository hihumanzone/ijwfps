package com.ijwfps;

import net.fabricmc.api.ModInitializer;

/**
 * Common entrypoint for IJWFPS. Performs lightweight environment logging with zero setup required.
 */
public final class IjwfpsMod implements ModInitializer {
    @Override
    public void onInitialize() {
        IjwfpsConfig.LOGGER.info(
                "IJWFPS initialized (Sodium={}, Iris={}, Lithium={}, MoreCulling={})",
                IjwfpsConfig.SODIUM_LOADED,
                IjwfpsConfig.IRIS_LOADED,
                IjwfpsConfig.LITHIUM_LOADED,
                IjwfpsConfig.MORE_CULLING_LOADED
        );
    }
}
