package com.twoandahalfdevs.dr_improvement.mixin;

import com.twoandahalfdevs.dr_improvement.client.ModConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
  // DR's nametags are text displays riding the entity, so hiding the ones riding you hides your nametag with its bar and
  // the mod's row under it
  @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
  private void hideOwnNametag(Entity entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
    if (ModConfig.INSTANCE.getSettings().getHideOwnNametag() && entity instanceof Display.TextDisplay && entity.getVehicle() instanceof LocalPlayer) {
      cir.setReturnValue(false);
    }
  }
}
