package com.ijwfps.mixin.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Avoids rebuilding identical hovered {@link SlotWidget} tooltips every frame while hovering static
 * inventory stacks ({@code V3-B6}). Invalidates immediately on stack, slot, modifier-key, or
 * advanced-tooltip changes, and periodically refreshes on client tick boundaries.
 */
@Mixin(SlotWidget.class)
public abstract class SlotWidgetTooltipCacheMixin {
    @Shadow
    @Final
    private Slot slot;

    @Shadow
    @Final
    protected Minecraft minecraft;

    @Shadow
    private void updateTooltip() {}

    @Unique
    private boolean ijwfps$hasTooltipCache = false;

    @Unique
    private ItemStack ijwfps$lastStack = ItemStack.EMPTY;

    @Unique
    private int ijwfps$lastSlotIndex = -1;

    @Unique
    private int ijwfps$lastModifiers = -1;

    @Unique
    private boolean ijwfps$lastAdvanced = false;

    @Unique
    private long ijwfps$lastTickBucket = Long.MIN_VALUE;

    @Redirect(
            method = "extractTooltipForNextRenderPass",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/inventory/SlotWidget;updateTooltip()V"))
    private void ijwfps$cachedUpdateTooltip(SlotWidget self) {
        ItemStack current = this.slot.getItem();
        if (current.isEmpty()) {
            this.ijwfps$hasTooltipCache = false;
            this.ijwfps$lastStack = ItemStack.EMPTY;
            this.updateTooltip();
            return;
        }
        int mods = (this.minecraft.hasShiftDown() ? 1 : 0)
                | (this.minecraft.hasControlDown() ? 2 : 0)
                | (this.minecraft.hasAltDown() ? 4 : 0);
        boolean adv = this.minecraft.options.advancedItemTooltips;
        long tickBucket = this.minecraft.level != null ? (this.minecraft.level.getGameTime() >> 2) : Long.MIN_VALUE;
        if (this.ijwfps$hasTooltipCache
                && this.ijwfps$lastSlotIndex == this.slot.index
                && this.ijwfps$lastModifiers == mods
                && this.ijwfps$lastAdvanced == adv
                && this.ijwfps$lastTickBucket == tickBucket
                && ItemStack.matches(this.ijwfps$lastStack, current)) {
            return;
        }
        this.ijwfps$lastSlotIndex = this.slot.index;
        this.ijwfps$lastModifiers = mods;
        this.ijwfps$lastAdvanced = adv;
        this.ijwfps$lastTickBucket = tickBucket;
        this.ijwfps$lastStack = current.copy();
        this.ijwfps$hasTooltipCache = true;
        this.updateTooltip();
    }

    @Inject(method = "onStopHovering", at = @At("HEAD"))
    private void ijwfps$clearTooltipCache(CallbackInfo ci) {
        this.ijwfps$hasTooltipCache = false;
        this.ijwfps$lastStack = ItemStack.EMPTY;
    }
}
