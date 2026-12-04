package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.twoandahalfdevs.dr_improvement.client.DrHud;
import com.twoandahalfdevs.dr_improvement.client.MovablePanels;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

@Mixin(BossHealthOverlay.class)
public class BossBarMixin {
  @Shadow
  @Final
  private Map<UUID, LerpingBossEvent> events;

  // After vanilla applies the packet, so a bar it adds already exists to be renamed
  @Inject(method = "update", at = @At("TAIL"))
  private void readDrHud(ClientboundBossEventPacket packet, CallbackInfo ci) {
    DrHud.onBossEvent(packet, events);
  }

  @Inject(method = "reset", at = @At("TAIL"))
  private void clearDrHud(CallbackInfo ci) {
    DrHud.onBarsCleared();
  }

  // Each title draws with the panels the player moved taken out of it, and those drawn where they put them
  @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
  private void extractTitle(GuiGraphicsExtractor graphics, Font font, Component title, int x, int y, int color, Operation<Void> original) {
    MovablePanels.extractTitle(graphics, font, title, x, y, color, rest -> original.call(graphics, font, rest, x, y, color));
  }
}
