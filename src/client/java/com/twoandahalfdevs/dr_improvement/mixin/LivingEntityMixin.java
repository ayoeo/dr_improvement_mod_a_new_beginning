package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.twoandahalfdevs.dr_improvement.client.DrImprovementModClientKt;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
  // The client runs the same fall damage check as the server when you land, which tells a guard block of fall damage
  // apart from a blocked attack
  @ModifyExpressionValue(method = "causeFallDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;calculateFallDamage(DF)I"))
  private int noteDamagingFall(int damage) {
    if (damage > 0 && (Object) this instanceof LocalPlayer) {
      DrImprovementModClientKt.INSTANCE.onDamagingFall();
    }
    return damage;
  }
}
