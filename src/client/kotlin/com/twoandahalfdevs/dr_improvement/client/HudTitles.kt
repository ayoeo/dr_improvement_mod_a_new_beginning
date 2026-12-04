package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import java.util.Optional

// A stretch of a title in one style, with what it says for reading DR's HUD
data class StyledRun(val style: Style, val run: HudRun)

// The boss bar titles DR draws its HUD with: split into runs to read, and redrawn with parts of them blanked out
object HudTitles {
  private val HUD_FONT = FontDescription.Resource(Identifier.fromNamespaceAndPath("dungeonrealms", "hud"))
  val HUD_STYLE: Style = Style.EMPTY.withFont(HUD_FONT)

  fun runsOf(text: Component): List<StyledRun> {
    val pieces = ArrayList<Pair<Style, String>>()
    text.visit({ style, string ->
      pieces += style to string
      Optional.empty<Unit>()
    }, Style.EMPTY)
    return joinRuns(pieces).map { (style, string) ->
      StyledRun(style, HudRun(style.color?.value, string, headOf(style)))
    }
  }

  private fun headOf(style: Style): String? =
    (style.font as? FontDescription.PlayerSprite)?.profile()?.partialProfile()?.id()?.toString()

  // The title with each hidden stretch swapped for spaces as wide, so everything after it keeps its place, or null
  // when nothing was hidden
  fun blank(runs: List<StyledRun>, hidden: List<(Int) -> Boolean>, glyphs: HudGlyphs): Component? {
    val font = Minecraft.getInstance().font
    val title = Component.empty()
    var changed = false

    runs.forEachIndexed { index, (style, run) ->
      val isHidden = hidden[index]
      val codePoints = run.text.codePoints().toArray()
      var start = 0
      while (start < codePoints.size) {
        val hide = isHidden(codePoints[start])
        var end = start + 1
        while (end < codePoints.size && isHidden(codePoints[end]) == hide) end++

        val stretch = String(codePoints, start, end - start)
        val spaces = if (hide) glyphs.spacesFor(font.width(FormattedText.of(stretch, style))) else null
        if (spaces != null) {
          // Bold would widen each space
          title.append(Component.literal(spaces).withStyle(style.withBold(false).withFont(HUD_FONT)))
          changed = true
        } else {
          title.append(Component.literal(stretch).withStyle(style))
        }
        start = end
      }
    }

    return if (changed) title else null
  }
}
