package com.ijwfps.mixin.d7_ui.glyph_pose_scratch;

import com.ijwfps.core.render.ReusableGuiGlyphVisitor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses a single {@link ReusableGuiGlyphVisitor} across all {@code GuiTextRenderState} items in
 * {@link GuiRenderer#prepareText()}, eliminating per-text anonymous visitor allocations.
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererPrepareTextMixin {
    @Shadow
    @Final
    private GuiRenderState renderState;

    @Unique
    private ReusableGuiGlyphVisitor ijwfps$glyphVisitor;

    @Inject(method = "prepareText", at = @At("HEAD"), cancellable = true)
    private void ijwfps$prepareTextReusableVisitor(CallbackInfo ci) {
        ReusableGuiGlyphVisitor visitor = this.ijwfps$glyphVisitor;
        if (visitor == null) {
            visitor = new ReusableGuiGlyphVisitor(this.renderState);
            this.ijwfps$glyphVisitor = visitor;
        }
        this.renderState.forEachText(visitor);
        visitor.clearRefs();
        ci.cancel();
    }
}
