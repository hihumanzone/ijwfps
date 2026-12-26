package com.ijwfps.mixin.d1_boot.font_reload_lazy_fix;

import com.ijwfps.core.assets.UnihexGlyphInfoTable;
import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Replaces per-call anonymous {@link GlyphInfo} allocations in {@link UnihexProvider.Glyph#info()}
 * with {@link UnihexGlyphInfoTable} (RFC-037).
 */
@Mixin(UnihexProvider.Glyph.class)
public abstract class UnihexGlyphInfoFastMixin {
    @Shadow
    public abstract int width();

    /**
     * @author IJWFPS
     * @reason Return pre-allocated immutable GlyphInfo matching exact vanilla advance/shadow/bold offsets.
     */
    @Overwrite
    public GlyphInfo info() {
        return UnihexGlyphInfoTable.forWidth(this.width());
    }
}
