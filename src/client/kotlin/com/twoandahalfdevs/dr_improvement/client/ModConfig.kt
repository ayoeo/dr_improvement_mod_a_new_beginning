package com.twoandahalfdevs.dr_improvement.client

import com.google.gson.GsonBuilder
import net.fabricmc.loader.api.FabricLoader
import java.io.FileReader
import java.io.FileWriter

data class ConfigData(
  var reduceInputLag: Boolean = true,
  var clickLock: Boolean = false,
  var clickLockHoldMillis: Int = 1000,
  var partyNametags: Boolean = true,
  var hideOwnNametag: Boolean = false,
  var showLatencyFlash: Boolean = false,
  var colorBlindOutline: Boolean = false,
  var elementIndicators: Boolean = true,
  var showMonsterHealth: Boolean = false,
  var showPotionInfo: Boolean = true,
  var showCrossbowBolts: Boolean = true,
  var showCooldownInfo: Boolean = true,
  var showDashInfo: Boolean = true,
  var crosshairPotionHud: Boolean = true,
  var showCombatInfo: Boolean = true,
  var showRogueInfo: Boolean = true,
  var filterNPCsFromMinimap: Boolean = true,
  var fixNamesForMinimap: Boolean = true,
  var minimapNameScale: Int = 0,

  var shadowmeldPoints: Int = 0,
  var justMyNaturePoints: Int = 0,

  // Where /exportset writes. Blank means dr_improvement_mod/exports in the game folder.
  var exportFolder: String = "",

  // The panels the player has moved or put in the tab menu, from the HUD layout editor
  var hudPanels: MutableMap<HudPanel, PanelSettings> = mutableMapOf(),
)

object ModConfig {
  private val GSON = GsonBuilder().setPrettyPrinting().create()
  private val CONFIG_FILE = FabricLoader.getInstance().configDir.resolve("dr_improvement_mod.json").toFile()

  var settings: ConfigData = ConfigData()
    private set

  fun save() {
    try {
      FileWriter(CONFIG_FILE).use { writer ->
        GSON.toJson(settings, writer)
      }
    } catch (_: Exception) {
    }
  }

  fun load() {
    if (CONFIG_FILE.exists()) {
      try {
        FileReader(CONFIG_FILE).use { reader ->
          settings = GSON.fromJson(reader, ConfigData::class.java)
        }
      } catch (_: Exception) {
        settings = ConfigData()
        save()
      }
    } else {
      settings = ConfigData()
      save()
    }
  }
}