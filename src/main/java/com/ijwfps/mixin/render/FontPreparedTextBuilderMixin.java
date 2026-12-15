package com.ijwfps.mixin.render;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.EmptyArea;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces up to three {@code ArrayList.iterator()} allocations per rendered text block in
 * {@code Font$PreparedTextBuilder.visit} with direct indexed loops.
 */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public abstract class FontPreparedTextBuilderMixin {
    @Shadow
    @Final
    Font this$0;

    @Shadow
    @Final
    private int backgroundColor;

    @Shadow
    private float backgroundLeft;

    @Shadow
    private float backgroundTop;

    @Shadow
    private float backgroundRight;

    @Shadow
    private float backgroundBottom;

    @Shadow
    @Final
    private List<TextRenderable.Styled> glyphs;

    @Shadow
    private List<TextRenderable> effects;

    @Shadow
    private List<EmptyArea> emptyAreas;

    /**
     * @author IJWFPS
     * @reason Avoids ArrayList iterator allocations per rendered string across HUD, tooltips, F3, and signs.
     */
    @Overwrite
    public void visit(Font.GlyphVisitor visitor) {
        if (ARGB.alpha(this.backgroundColor) != 0) {
            visitor.acceptEffect(((FontAccessor) this.this$0)
                    .ijwfps$getProvider()
                    .effect()
                    .createEffect(
                            this.backgroundLeft,
                            this.backgroundTop,
                            this.backgroundRight,
                            this.backgroundBottom,
                            -0.01F,
                            this.backgroundColor,
                            0,
                            0.0F));
        }
        List<TextRenderable.Styled> glyphList = this.glyphs;
        for (int i = 0, n = glyphList.size(); i < n; i++) {
            visitor.acceptGlyph(glyphList.get(i));
        }
        List<TextRenderable> effectList = this.effects;
        if (effectList != null) {
            for (int i = 0, n = effectList.size(); i < n; i++) {
                visitor.acceptEffect(effectList.get(i));
            }
        }
        List<EmptyArea> emptyList = this.emptyAreas;
        if (emptyList != null) {
            for (int i = 0, n = emptyList.size(); i < n; i++) {
                visitor.acceptEmptyArea(emptyList.get(i));
            }
        }
    }
}
