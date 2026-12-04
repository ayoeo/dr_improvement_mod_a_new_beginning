package com.twoandahalfdevs.dr_improvement.mixin;

import com.twoandahalfdevs.dr_improvement.client.NametagMaxHealthHolder;
import com.twoandahalfdevs.dr_improvement.client.PlayerNametags;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Display.TextDisplay.class)
public class TextDisplayMixin implements NametagMaxHealthHolder {
  @Shadow
  @Final
  private static EntityDataAccessor<Component> DATA_TEXT_ID;

  @Unique
  private Float maxHealth;

  @Override
  public Float getDrMaxHealth() {
    return this.maxHealth;
  }

  @Override
  public void setDrMaxHealth(float maxHealth) {
    this.maxHealth = maxHealth;
  }

  // Recolors party nametags once as their text arrives, so the in-world nametag and the minimap both pick it up.
  // Setting the text runs this again, but the recolored text is no longer a purple party nametag.
  @Inject(method = "onSyncedDataUpdated", at = @At("HEAD"))
  private void recolorPartyNametag(EntityDataAccessor<?> accessor, CallbackInfo ci) {
    var self = (Display.TextDisplay) (Object) this;
    if (!DATA_TEXT_ID.equals(accessor) || !self.level().isClientSide()) {
      return;
    }

    var recolored = PlayerNametags.recolorParty(self.getText());
    if (recolored != null) {
      self.setText(recolored);
    }
  }
}
