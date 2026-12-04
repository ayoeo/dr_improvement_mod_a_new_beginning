package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import net.minecraft.world.entity.player.Player
import java.util.Optional

// DR colors the guild tag and the "[Lv 100 ROG]" part of a player's nametag by how they relate to you: dark green for
// your guild, light purple for your party, and aqua for everyone else
object PlayerNametags {
  private val PARTY_COLOR = TextColor.GREEN

  // DR's NPCs are player entities named like "Banker" plus private-use characters, which a real account can't have
  private val USERNAME = Regex("[A-Za-z0-9_]{1,16}")

  @JvmStatic
  fun isNpc(player: Player) = !USERNAME.matches(player.gameProfile.name())

  private fun levelColor(text: Component): TextColor? = text.visit(
    FormattedText.StyledContentConsumer { style, segment ->
      if ("[Lv" in segment) Optional.ofNullable(style.color) else Optional.empty()
    },
    Style.EMPTY,
  ).orElse(null)

  @JvmStatic
  fun isFriendly(text: Component): Boolean {
    val color = levelColor(text)?.value ?: return false
    return color == TextColor.DARK_GREEN.value || color == TextColor.LIGHT_PURPLE.value || color == PARTY_COLOR.value
  }

  // The party member's nametag with its purple parts in light green, or null if it isn't a party member's
  @JvmStatic
  fun recolorParty(text: Component): Component? {
    if (!ModConfig.settings.partyNametags || levelColor(text)?.value != TextColor.LIGHT_PURPLE.value) return null

    // Only the first line, the health bar below it keeps DR's colors
    val recolored = Component.empty()
    var firstLine = true
    text.visit(
      FormattedText.StyledContentConsumer { style, segment ->
        val purple = style.color?.value == TextColor.LIGHT_PURPLE.value
        recolored.append(Component.literal(segment).setStyle(if (firstLine && purple) style.withColor(PARTY_COLOR) else style))
        if ('\n' in segment) {
          firstLine = false
        }
        Optional.empty<Unit>()
      },
      Style.EMPTY,
    )
    return recolored
  }
}
