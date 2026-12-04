package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import com.twoandahalfdevs.dr_improvement.client.ClickLock;
import com.twoandahalfdevs.dr_improvement.client.DrImprovementModClientKt;
import com.twoandahalfdevs.dr_improvement.client.ModConfig;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseMixin {
  @Inject(method = "onButton", at = @At("HEAD"))
  private void onMouseInput(long window, MouseButtonInfo input, int action, CallbackInfo ci) {
    if (action == 1 && ModConfig.INSTANCE.getSettings().getShowLatencyFlash()) {
      DrImprovementModClientKt.lastClickTime = System.currentTimeMillis();
    }
  }

  // Only reached for in-game input, screens consume theirs earlier
  @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V"))
  private void applyClickLock(InputConstants.Key key, boolean pressed, Operation<Void> original) {
    ClickLock.INSTANCE.onMouseButton(key, pressed, () -> original.call(key, pressed));
  }
}
