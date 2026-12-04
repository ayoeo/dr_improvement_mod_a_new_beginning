package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.twoandahalfdevs.dr_improvement.client.ModConfig;
import com.twoandahalfdevs.dr_improvement.client.PlayerNametags;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.hud.minimap.element.render.MinimapElementGraphics;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.lib.client.graphics.XaeroBufferProvider;

@Mixin(value = xaero.hud.minimap.radar.render.element.RadarRenderer.class, remap = false)
public class MixinRadarRenderer {
  @Inject(method = "renderElement(Lnet/minecraft/world/entity/Entity;ZZDFDDLxaero/hud/minimap/element/render/MinimapElementRenderInfo;Lxaero/hud/minimap/element/render/MinimapElementGraphics;Lxaero/lib/client/graphics/XaeroBufferProvider;)Z", at = @At("HEAD"), cancellable = true)
  private void filterNPCs(Entity entity, boolean highlighted, boolean outOfBounds, double optionalDepth, float optionalScale, double partialX, double partialY, MinimapElementRenderInfo renderInfo, MinimapElementGraphics guiGraphics, XaeroBufferProvider vanillaBufferSource, CallbackInfoReturnable<Boolean> cir) {
    if (!(entity instanceof Player player) || !ModConfig.INSTANCE.getSettings().getFilterNPCsFromMinimap())
      return;

    if (PlayerNametags.isNpc(player)) {
      cir.cancel();
    }
  }

  // Scale nametags for avatars.
  @WrapOperation(method = "renderLabel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
  private void scalePlayerLabel(PoseStack matrixStack, float x, float y, float z, Operation<Void> original, @Local(argsOnly = true, ordinal = 0) Entity e) {
    float scale = e instanceof Avatar ? 1.0f + ModConfig.INSTANCE.getSettings().getMinimapNameScale() * 0.01f : 1.0f;
    original.call(matrixStack, x * scale, y * scale, z);
  }
}
