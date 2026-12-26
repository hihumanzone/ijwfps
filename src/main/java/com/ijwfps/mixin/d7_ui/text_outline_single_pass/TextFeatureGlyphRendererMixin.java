package com.ijwfps.mixin.d7_ui.text_outline_single_pass;

import com.ijwfps.bridge.render.GlyphRendererAccess;
import com.ijwfps.bridge.render.TextFeatureBuilderAccess;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes pose, light, display mode, and {@code getVertexBuilder} on
 * {@code TextFeatureRenderer$GlyphRenderer}.
 */
@Mixin(targets = "net.minecraft.client.renderer.feature.TextFeatureRenderer$GlyphRenderer")
public abstract class TextFeatureGlyphRendererMixin implements GlyphRendererAccess {
    @Shadow
    @Final
    private TextFeatureRenderer this$0;

    @Shadow
    @Final
    private Matrix4f pose;

    @Shadow
    private int lightCoords;

    @Shadow
    private Font.DisplayMode displayMode;

    @Override
    public Matrix4f ijwfps$pose() {
        return this.pose;
    }

    @Override
    public int ijwfps$lightCoords() {
        return this.lightCoords;
    }

    @Override
    public Font.DisplayMode ijwfps$displayMode() {
        return this.displayMode;
    }

    @Override
    public void ijwfps$setDisplayMode(Font.DisplayMode mode) {
        this.displayMode = mode;
    }

    @Override
    public VertexConsumer ijwfps$getVertexBuilder(RenderType renderType) {
        return ((TextFeatureBuilderAccess) this.this$0).ijwfps$getVertexBuilder(renderType);
    }
}
