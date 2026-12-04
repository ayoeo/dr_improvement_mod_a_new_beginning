package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.twoandahalfdevs.dr_improvement.client.DrHud;
import com.twoandahalfdevs.dr_improvement.client.MovablePanels;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class InGameHudMixin {
  @Shadow
  private int overlayMessageTime;

  @Unique
  private static int oldTime = 0;

  @ModifyExpressionValue(method = "extractPlayerHealth", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getAbsorptionAmount()F"))
  private float scaleOverhealth(float absorption) {
    return DrHud.absorption(absorption);
  }

  @ModifyExpressionValue(method = "extractArmor", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getArmorValue()I"))
  private static int scaleGuard(int armor) {
    return DrHud.armor(armor);
  }

  @Inject(method = "extractRenderState", at = @At("HEAD"))
  private void renderHead(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
    oldTime = this.overlayMessageTime;
    MovablePanels.beginFrame();
  }

  // The layout editor can hold the tab menu open, to place panels in it
  @ModifyExpressionValue(method = "extractTabList", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
  private boolean holdTabMenuWhileEditing(boolean down) {
    return down || MovablePanels.showsTabMenu();
  }

  @Inject(method = "extractTabList", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V", shift = At.Shift.AFTER))
  private void extractTabMenuPanels(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
    MovablePanels.extractTabMenuPanels(context);
  }

  @Inject(method = "extractRenderState", at = @At("TAIL"))
  private void renderTail(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
    this.overlayMessageTime = oldTime;
  }
}
