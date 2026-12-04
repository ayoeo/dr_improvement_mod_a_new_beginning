package com.twoandahalfdevs.dr_improvement.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.twoandahalfdevs.dr_improvement.client.ClickLock;
import com.twoandahalfdevs.dr_improvement.client.ModConfig;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {
  @Shadow
  @Final
  private SDLEventHandler sdlEventHandler;

  @Inject(method = "handleKeybinds", at = @At("TAIL"))
  private void handleKeybindsTail(CallbackInfo ci) {
    ClickLock.INSTANCE.afterHandleKeybinds();
  }

  // Poll before renderFrame, not inside it: GameRenderer.extract snapshots whether to draw the level,
  // so a disconnect clicked mid-frame would draw a level whose renderer was already freed (Sodium NPE)
  @Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V"))
  private void reduceInputLag(boolean advanceGameTime, CallbackInfo ci) {
    if (ModConfig.INSTANCE.getSettings().getReduceInputLag()) {
      RenderSystem.pollEvents(sdlEventHandler);
    }
  }
}
