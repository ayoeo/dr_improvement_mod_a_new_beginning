package com.twoandahalfdevs.dr_improvement.mixin;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ItemCooldowns.class)
public interface ItemCooldownManagerAccessor {
  @Accessor("cooldowns")
  Map<Identifier, Object> getCooldowns();

  @Accessor("tickCount")
  int getTickCount();
}
