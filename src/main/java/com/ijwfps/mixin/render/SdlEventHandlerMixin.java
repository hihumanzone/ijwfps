package com.ijwfps.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.SDLEventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_KeyboardEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates per-poll native {@code SDL_Event.malloc()}/{@code close()} churn inside
 * {@link SDLEventHandler#pollEvents()} without replacing the method body (preserving full
 * {@code Dynamic FPS} and {@code Ixeris} compatibility), and fixes {@link #handleKeyEvent} to
 * eagerly capture window handles before scheduling onto Minecraft's executor.
 */
@Mixin(SDLEventHandler.class)
public abstract class SdlEventHandlerMixin {
    @Unique
    private static final ThreadLocal<SDL_Event> IJWFPS_EVENT_SCRATCH =
            ThreadLocal.withInitial(SDL_Event::malloc);

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private static long getWindowHandle(SDL_Event event) {
        return 0L;
    }

    @Shadow
    private static @Nullable Integer getKeyAction(SDL_KeyboardEvent event) {
        return null;
    }

    @Redirect(
            method = "pollEvents",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDL_Event;malloc()Lorg/lwjgl/sdl/SDL_Event;"))
    private SDL_Event ijwfps$reuseScratchEvent() {
        return IJWFPS_EVENT_SCRATCH.get();
    }

    @WrapOperation(
            method = "pollEvents",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDL_Event;close()V"))
    private void ijwfps$skipScratchClose(SDL_Event instance, Operation<Void> original) {
        if (instance != IJWFPS_EVENT_SCRATCH.get()) {
            original.call(instance);
        }
    }

    /**
     * @author IJWFPS
     * @reason Eagerly captures the window handle before scheduling onto Minecraft's main executor so
     * reusing SDL_Event across poll iterations never aliases a subsequent event.
     */
    @Overwrite
    private void handleKeyEvent(SDL_Event event) {
        SDL_KeyboardEvent keyEvent = event.key();
        Integer action = getKeyAction(keyEvent);
        if (action != null) {
            KeyEvent key = new KeyEvent(keyEvent.scancode(), keyEvent.key(), keyEvent.mod(), keyEvent.repeat());
            long handle = getWindowHandle(event);
            this.minecraft.execute(() -> this.minecraft.keyboardHandler.keyPress(handle, action, key));
        }
    }
}
