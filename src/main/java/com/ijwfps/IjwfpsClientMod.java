package com.ijwfps;

import net.fabricmc.api.ClientModInitializer;

/**
 * Client entrypoint for IJWFPS.
 */
public final class IjwfpsClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        IjwfpsConfig.LOGGER.debug("IJWFPS client hooks ready.");
    }
}
