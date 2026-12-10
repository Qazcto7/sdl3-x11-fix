package com.kazim.sdl3x11fix.mixin;

import com.kazim.sdl3x11fix.Sdl3X11Fix;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.util.TimeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderSystem.class)
public abstract class RenderSystemMixin {
    @Inject(method = "initBackendSystem", at = @At("HEAD"))
    private static void sdl3x11fix$beforeInitBackendSystem(CallbackInfoReturnable<TimeSource.NanoTimeSource> cir) {
        Sdl3X11Fix.applyBeforeSdlInit();
    }

    @Inject(method = "initBackendSystem", at = @At("RETURN"))
    private static void sdl3x11fix$afterInitBackendSystem(CallbackInfoReturnable<TimeSource.NanoTimeSource> cir) {
        Sdl3X11Fix.logActiveDriverAfterInit();
    }
}
