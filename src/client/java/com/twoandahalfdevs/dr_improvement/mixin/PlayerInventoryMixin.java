package com.twoandahalfdevs.dr_improvement.mixin;

import com.twoandahalfdevs.dr_improvement.client.ClickLock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Inventory.class)
public class PlayerInventoryMixin {
  @Shadow
  @Final
  public Player player;

  @Shadow
  private int selected;

  // Every hotbar change (scroll, number keys, server packets) goes through here, after the slot is validated.
  // Running before the write means the same input pass can't attack or use with the new item.
  @Inject(method = "setSelectedSlot", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Inventory;selected:I", opcode = Opcodes.PUTFIELD))
  private void updateClickLock(int newSelected, CallbackInfo ci) {
    if (this.player instanceof LocalPlayer && newSelected != this.selected) {
      ClickLock.INSTANCE.onSelectedSlotChanged(newSelected, ((Inventory) (Object) this).getItem(newSelected));
    }
  }
}
