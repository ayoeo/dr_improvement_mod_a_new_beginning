package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
  @Shadow
  @Final
  private Minecraft minecraft;

  // A held key repeats, and vanilla counts each repeat as another click of every mapping on the key. A hotbar key's
  // click selects its slot, so holding one would keep selecting it, switching back to it each time DR moves you off an
  // ability. Hotbar keys keep only the press, and other mappings on the key still repeat.
  @WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
  private void ignoreHotbarRepeats(InputConstants.Key key, Operation<Void> original, @Local(argsOnly = true) int action) {
    if (action != InputConstants.REPEAT) {
      original.call(key);
      return;
    }

    // Clicks from the press itself that haven't been handled yet are kept
    var hotbar = this.minecraft.options.keyHotbarSlots;
    int[] clicks = new int[hotbar.length];
    for (int i = 0; i < hotbar.length; i++) {
      clicks[i] = ((KeyMappingAccessor) hotbar[i]).getClickCount();
    }
    original.call(key);
    for (int i = 0; i < hotbar.length; i++) {
      ((KeyMappingAccessor) hotbar[i]).setClickCount(clicks[i]);
    }
  }
}
