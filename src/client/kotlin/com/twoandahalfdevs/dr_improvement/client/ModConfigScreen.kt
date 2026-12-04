package com.twoandahalfdevs.dr_improvement.client

import com.terraformersmc.modmenu.api.ConfigScreenFactory
import com.terraformersmc.modmenu.api.ModMenuApi
import me.shedaniel.clothconfig2.api.ConfigBuilder
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

class ModMenuIntegration : ModMenuApi {
  override fun getModConfigScreenFactory(): ConfigScreenFactory<*> {
    return ConfigScreenFactory(ModConfigScreen::create)
  }
}

object ModConfigScreen {
  fun create(parent: Screen): Screen {
    val builder = ConfigBuilder.create().setParentScreen(parent).setTitle(Component.literal("DR Improvement Mod Settings"))

    builder.setSavingRunnable(ModConfig::save)

    val general = builder.getOrCreateCategory(Component.literal("General"))
    val entryBuilder = builder.entryBuilder()

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Reduce Input Lag"),
        ModConfig.settings.reduceInputLag
      ).setDefaultValue(true)
        .setTooltip(Component.literal("Reduces input lag by polling for new inputs just before rendering the next frame."))
        .setSaveConsumer { newValue -> ModConfig.settings.reduceInputLag = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Click Lock"),
        ModConfig.settings.clickLock
      ).setDefaultValue(false)
        .setTooltip(Component.literal("Holding left click with a pickaxe keeps it held after you let go, basically like windows click lock."))
        .setSaveConsumer { newValue -> ModConfig.settings.clickLock = newValue }.build()
    )

    // In tenths of a second
    general.addEntry(
      entryBuilder.startIntSlider(
        Component.literal("Click Lock Hold Time"),
        (ModConfig.settings.clickLockHoldMillis / 100).coerceIn(3, 30),
        3,
        30
      ).setDefaultValue(10)
        .setTextGetter { value -> Component.literal("${value / 10.0}s") }
        .setTooltip(Component.literal("How long you have to hold left click to lock or unlock it."))
        .setSaveConsumer { newValue -> ModConfig.settings.clickLockHoldMillis = newValue * 100 }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(Component.literal("Party Nametags"), ModConfig.settings.partyNametags)
        .setDefaultValue(true).setTooltip(Component.literal("Shows party nametags as light green instead of purple."))
        .setSaveConsumer { newValue -> ModConfig.settings.partyNametags = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(Component.literal("Hide Own Nametag"), ModConfig.settings.hideOwnNametag)
        .setDefaultValue(false)
        .setTooltip(Component.literal("What nametag I don't see a nametag"))
        .setSaveConsumer { newValue -> ModConfig.settings.hideOwnNametag = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Latency Flash"),
        ModConfig.settings.showLatencyFlash
      ).setDefaultValue(false).setTooltip(Component.literal("Flashes the screen white on click (for testing latency)."))
        .setSaveConsumer { newValue -> ModConfig.settings.showLatencyFlash = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Colorblind Glow"),
        ModConfig.settings.colorBlindOutline
      ).setDefaultValue(false).setTooltip(Component.literal("Changes outline colors for riph."))
        .setSaveConsumer { newValue -> ModConfig.settings.colorBlindOutline = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(Component.literal("Element Indicators"), ModConfig.settings.elementIndicators)
        .setDefaultValue(true)
        .setTooltip(Component.literal("Shows debuffs under nametags."))
        .setSaveConsumer { newValue -> ModConfig.settings.elementIndicators = newValue }
        .build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(Component.literal("Show Monster Health"), ModConfig.settings.showMonsterHealth)
        .setDefaultValue(false)
        .setTooltip(Component.literal("Shows the hp on monster health bars. This can be toggled with a keybind."))
        .setSaveConsumer { newValue -> ModConfig.settings.showMonsterHealth = newValue }
        .build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Potion Info"),
        ModConfig.settings.showPotionInfo
      ).setDefaultValue(true).setTooltip(Component.literal("Shows potion count and cooldown near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showPotionInfo = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Crossbow Bolts"),
        ModConfig.settings.showCrossbowBolts
      ).setDefaultValue(true)
        .setTooltip(Component.literal("Shows the bolts loaded in your crossbow near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showCrossbowBolts = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Combat Info"),
        ModConfig.settings.showCombatInfo
      ).setDefaultValue(true).setTooltip(Component.literal("Shows combat time near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showCombatInfo = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Rogue Info"),
        ModConfig.settings.showRogueInfo
      ).setDefaultValue(true).setTooltip(Component.literal("Shows Rogue bonus timers near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showRogueInfo = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Cooldown Info"),
        ModConfig.settings.showCooldownInfo
      ).setDefaultValue(true).setTooltip(Component.literal("Shows ability cooldown near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showCooldownInfo = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Show Dash Info"),
        ModConfig.settings.showDashInfo
      ).setDefaultValue(true).setTooltip(Component.literal("Shows dash cooldown near the crosshair."))
        .setSaveConsumer { newValue -> ModConfig.settings.showDashInfo = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Crosshair Potion HUD"),
        ModConfig.settings.crosshairPotionHud
      ).setDefaultValue(true)
        .setTooltip(Component.literal("Shows your elemental debuffs either side of the crosshair, and slowness under the dash."))
        .setSaveConsumer { newValue -> ModConfig.settings.crosshairPotionHud = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Filter NPCs from Minimap"), ModConfig.settings.filterNPCsFromMinimap
      ).setDefaultValue(true).setTooltip(Component.literal("Filters DR NPCs from Xaero's radar."))
        .setSaveConsumer { newValue -> ModConfig.settings.filterNPCsFromMinimap = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startBooleanToggle(
        Component.literal("Fix Name Colors for Minimap"), ModConfig.settings.fixNamesForMinimap
      ).setDefaultValue(true).setTooltip(Component.literal("Shows DR's player nametags on Xaero's radar."))
        .setSaveConsumer { newValue -> ModConfig.settings.fixNamesForMinimap = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startIntSlider(
        Component.literal("Minimap Name Scale"),
        ModConfig.settings.minimapNameScale,
        0,
        100
      ).setDefaultValue(0).setTooltip(Component.literal("Custom multiplier for Xaero's Minimap name scale."))
        .setSaveConsumer { newValue -> ModConfig.settings.minimapNameScale = newValue }.build()
    )

    general.addEntry(
      entryBuilder.startIntSlider(Component.literal("Shadowmeld Points"), ModConfig.settings.shadowmeldPoints, 0, 10)
        .setDefaultValue(5)
        .setTooltip(Component.literal("Sets Rogue 'Shadowmeld' node points."))
        .setSaveConsumer { newValue -> ModConfig.settings.shadowmeldPoints = newValue }
        .build()
    )

    general.addEntry(
      entryBuilder.startIntSlider(Component.literal("Just My Nature Points"), ModConfig.settings.justMyNaturePoints, 0, 5)
        .setDefaultValue(2)
        .setTooltip(Component.literal("Sets Rogue 'It's Just My Nature' node points."))
        .setSaveConsumer { newValue -> ModConfig.settings.justMyNaturePoints = newValue }
        .build()
    )

    general.addEntry(
      entryBuilder.startStrField(Component.literal("Set Export Folder"), ModConfig.settings.exportFolder)
        .setDefaultValue("")
        .setTooltip(Component.literal("Where /exportset saves your set, for the build calculator. Leave blank for dr_improvement_mod/exports in the game folder."))
        .setSaveConsumer { newValue -> ModConfig.settings.exportFolder = newValue.trim() }
        .build()
    )

    return builder.build()
  }
}
