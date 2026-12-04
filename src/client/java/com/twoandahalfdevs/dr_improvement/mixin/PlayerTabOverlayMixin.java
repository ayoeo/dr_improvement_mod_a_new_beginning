package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.twoandahalfdevs.dr_improvement.client.MovablePanels;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
  // The header's lines, the first text the tab list draws, which DR draws the tab menu's book from
  @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)V", ordinal = 0))
  private void measureBook(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, int x, int y, int color, Operation<Void> original) {
    original.call(graphics, font, text, x, y, color);
    MovablePanels.onTabHeaderLine(font, text, x);
  }
}
