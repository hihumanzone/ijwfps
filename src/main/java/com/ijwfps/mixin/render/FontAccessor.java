package com.ijwfps.mixin.render;

import net.minecraft.client.gui.Font;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@code Font.provider} for zero-iterator glyph traversal inside {@code Font$PreparedTextBuilder}.
 */
@Mixin(Font.class)
public interface FontAccessor {
    @Accessor("provider")
    Font.Provider ijwfps$getProvider();
}
