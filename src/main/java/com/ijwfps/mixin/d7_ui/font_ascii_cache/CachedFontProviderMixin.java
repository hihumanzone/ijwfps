package com.ijwfps.mixin.d7_ui.font_ascii_cache;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Adds a reference-equality fast path ahead of {@link FontDescription#equals(Object)} inside
 * {@code FontManager$CachedFontProvider.glyphs}, avoiding {@code Identifier.equals} on the
 * singleton {@link FontDescription#DEFAULT} hot path.
 */
@Mixin(targets = "net.minecraft.client.gui.font.FontManager$CachedFontProvider")
public abstract class CachedFontProviderMixin {
    @WrapOperation(
            method = "glyphs",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/network/chat/FontDescription;equals(Ljava/lang/Object;)Z"))
    private boolean ijwfps$fastIdentityEquals(FontDescription instance, Object other, Operation<Boolean> original) {
        return instance == other || original.call(instance, other);
    }
}
