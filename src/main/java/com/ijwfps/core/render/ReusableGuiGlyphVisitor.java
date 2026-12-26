package com.ijwfps.core.render;

import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/**
 * Reusable {@link Font.GlyphVisitor} and {@link Consumer} for {@code GuiRenderer.prepareText()},
 * eliminating per-text anonymous visitor and lambda allocations.
 */
public final class ReusableGuiGlyphVisitor implements Font.GlyphVisitor, Consumer<GuiTextRenderState> {
    private final GuiRenderState renderState;
    private @Nullable Matrix3x2fc currentPose;
    private @Nullable ScreenRectangle currentScissor;

    public ReusableGuiGlyphVisitor(GuiRenderState renderState) {
        this.renderState = renderState;
    }

    @Override
    public void accept(GuiTextRenderState text) {
        this.currentPose = text.pose;
        this.currentScissor = text.scissor;
        text.ensurePrepared().visit(this);
    }

    @Override
    public void acceptRenderable(TextRenderable renderable) {
        this.renderState.addGlyphToCurrentLayer(
                new GlyphRenderState(this.currentPose, renderable, this.currentScissor));
    }

    public void clearRefs() {
        this.currentPose = null;
        this.currentScissor = null;
    }
}
