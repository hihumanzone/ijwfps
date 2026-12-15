package com.ijwfps.mixin.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates stream allocation, per-mip full-list iteration, empty array/lambda allocations, and
 * {@code CallbackInfo} overhead in {@code TextureAtlas.uploadAnimationFrames} while preserving
 * {@code cycleAnimationFrames} hooks (Sodium Extra) and Sodium's {@code needsToDraw()} tracking.
 */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasAnimationMixin {
    @Shadow
    private List<SpriteContents.AnimationState> animatedTexturesStates;

    @Shadow
    @Final
    private Identifier location;

    @Shadow
    private int maxMipLevel;

    @Shadow
    private GpuTextureView[] mipViews;

    @Unique
    private static final GpuTextureView[] IJWFPS_EMPTY_DEPTH = new GpuTextureView[0];

    @Unique
    private final List<SpriteContents.AnimationState> ijwfps$dirtyStates = new ArrayList<>();

    @Unique
    private Supplier<String> ijwfps$animateLabelSupplier;

    /**
     * @author IJWFPS
     * @reason Indexed dirty-sprite scan reusing label supplier and scratch list without Stream or CallbackInfo.
     */
    @Overwrite
    private void uploadAnimationFrames() {
        List<SpriteContents.AnimationState> states = this.animatedTexturesStates;
        List<SpriteContents.AnimationState> dirty = this.ijwfps$dirtyStates;
        dirty.clear();
        for (int i = 0, n = states.size(); i < n; i++) {
            SpriteContents.AnimationState state = states.get(i);
            if (state.needsToDraw()) {
                dirty.add(state);
            }
        }
        if (dirty.isEmpty()) {
            return;
        }
        if (this.ijwfps$animateLabelSupplier == null) {
            String label = "Animate " + this.location;
            this.ijwfps$animateLabelSupplier = () -> label;
        }
        int dirtyCount = dirty.size();
        for (int mip = 0; mip <= this.maxMipLevel; mip++) {
            try (RenderPass pass = RenderSystem.getDevice()
                    .createCommandEncoder()
                    .createRenderPass(
                            this.ijwfps$animateLabelSupplier,
                            RenderPassLayouts.COLOR_ONLY,
                            this.mipViews[mip],
                            IJWFPS_EMPTY_DEPTH)) {
                RenderSystem.bindDefaultUniforms(pass);
                for (int i = 0; i < dirtyCount; i++) {
                    SpriteContents.AnimationState state = dirty.get(i);
                    state.drawToAtlas(pass, state.getDrawUbo(mip));
                }
            }
        }
        dirty.clear();
    }
}
