package com.ijwfps.registry;

/**
 * The 12 equal-priority Minecraft / RenderPearl performance domains mapped in Phase 1.
 */
public enum Domain {
    D1_BOOT_ASSETS("d1", "Boot, Classloading, Registries & Assets"),
    D2_CLIENT_LOOP("d2", "Client Main Loop, Scheduling & Input"),
    D3_VULKAN_BACKEND("d3", "RenderPearl / Low-Level GPU Backend"),
    D4_RENDER_PIPELINE("d4", "Core Rendering Pipeline, FrameGraph, Sky & Post"),
    D5_MESHING_CULLING("d5", "Terrain Meshing, Culling & Chunk Rendering"),
    D6_ENTITIES_PARTICLES("d6", "Entities, Block Entities & Particles"),
    D7_UI_TEXT("d7", "UI, HUD, Text & Fonts"),
    D8_AUDIO("d8", "Audio & Streaming"),
    D9_SERVER_TICK("d9", "Server Tick Loop, Chunk Scheduling & Concurrency"),
    D10_WORLD_MECHANICS("d10", "World Mechanics, Physics, AI, Redstone, Fluids & Lighting"),
    D11_WORLDGEN("d11", "Worldgen, Noise, Biomes, Features & Structures"),
    D12_NET_IO("d12", "Networking, Serialization, NBT & Disk I/O");

    private final String code;
    private final String displayName;

    Domain(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String code() {
        return this.code;
    }

    public String displayName() {
        return this.displayName;
    }
}
