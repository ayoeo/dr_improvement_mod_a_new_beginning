package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.platform.InputConstants
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

// The mod's keys, in a category of their own in Controls
object Keybinds {
  private lateinit var toggleMonsterHealth: KeyMapping
  private lateinit var editHudLayout: KeyMapping

  fun init() {
    val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("dr_improvement_mod", "main"))
    toggleMonsterHealth = KeyMappingHelper.registerKeyMapping(
      KeyMapping("key.dr_improvement_mod.toggle_monster_health", InputConstants.KEY_K, category)
    )
    // Unbound until the player picks a key
    editHudLayout = KeyMappingHelper.registerKeyMapping(
      KeyMapping("key.dr_improvement_mod.edit_hud_layout", InputConstants.UNKNOWN.value, category)
    )
  }

  fun tick(minecraft: Minecraft) {
    while (editHudLayout.consumeClick()) {
      if (minecraft.gui.screen() == null) minecraft.gui.setScreen(HudLayoutScreen())
    }

    while (toggleMonsterHealth.consumeClick()) {
      val settings = ModConfig.settings
      settings.showMonsterHealth = !settings.showMonsterHealth
      ModConfig.save()
      // Says which way it went, as there may be no monster in sight to show it
      val message = if (settings.showMonsterHealth) "Monster health shown" else "Monster health hidden"
      minecraft.gui.hud.setOverlayMessage(Component.literal(message), false)
    }
  }
}
