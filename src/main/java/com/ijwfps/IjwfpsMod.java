package com.ijwfps;

import net.fabricmc.api.ModInitializer;

/**
 * Common entrypoint for IJWFPS. Performs lightweight environment logging with zero setup required.
 */
public final class IjwfpsMod implements ModInitializer {
    @Override
    public void onInitialize() {
        IjwfpsConfig.LOGGER.info(
                "IJWFPS initialized (Iris={}, Sodium={}, ImmediatelyFast={}, Lithium={}, MoreCulling={}, Ixeris={})",
                IjwfpsConfig.IRIS_LOADED,
                IjwfpsConfig.SODIUM_LOADED,
                IjwfpsConfig.IMMEDIATELY_FAST_LOADED,
                IjwfpsConfig.LITHIUM_LOADED,
                IjwfpsConfig.MORE_CULLING_LOADED,
                IjwfpsConfig.IXERIS_LOADED
        );
    }
}
