package com.ijwfps;

import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.IjwfpsRuntime;
import net.fabricmc.api.ModInitializer;

/**
 * Common entrypoint for IJWFPS. Performs lightweight environment logging with zero setup required.
 */
public final class IjwfpsMod implements ModInitializer {
    @Override
    public void onInitialize() {
        FeatureResolver.ResolutionResult res = IjwfpsRuntime.resolution();
        int total = FeatureRegistry.all().size();
        int active = res != null ? res.enabledFeatures().size() : total;
        int disabled = res != null ? res.disabledReasons().size() : 0;
        IjwfpsConfig.LOGGER.info(
                "IJWFPS initialized ({}/{} features active, {} disabled; Sodium={}, Iris={}, Lithium={}, MoreCulling={})",
                active,
                total,
                disabled,
                IjwfpsConfig.SODIUM_LOADED,
                IjwfpsConfig.IRIS_LOADED,
                IjwfpsConfig.LITHIUM_LOADED,
                IjwfpsConfig.MORE_CULLING_LOADED);
    }
}
