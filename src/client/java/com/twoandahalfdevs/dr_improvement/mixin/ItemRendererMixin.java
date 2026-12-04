package com.twoandahalfdevs.dr_improvement.mixin;

import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItems.class)
public class ItemRendererMixin {
  @Shadow
  private float mainHandHeight;

  @Shadow
  private float offHandHeight;

  @Shadow
  private ItemStack mainHandItem;

  @Shadow
  private ItemStack offHandItem;

  @Shadow
  private float oMainHandHeight;

  @Shadow
  private float oOffHandHeight;

  @Inject(method = "tick", at = @At("TAIL"))
  private void modifyEquipProgress(LocalPlayer player, CallbackInfo ci) {
    // No more annoying held item visual equip time reset when hitting stuff
    mainHandItem = player.getMainHandItem();
    offHandItem = player.getOffhandItem();
    mainHandHeight = oMainHandHeight = 1;
    offHandHeight = oOffHandHeight = 1;
  }
}
