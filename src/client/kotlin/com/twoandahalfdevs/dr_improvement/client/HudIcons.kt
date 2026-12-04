package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

// An icon with bold text stacked on the side of it away from the crosshair, both centred on it, for the lines by the
// crosshair. Unlike the text around them they're opaque: bold draws each glyph and its shadow twice a pixel apart, and
// translucent passes look blurred where they overlap.
object HudIcons {
  val ARROW: Identifier = Identifier.withDefaultNamespace("textures/item/arrow.png")
  val COOKED_FISH: Identifier = Identifier.withDefaultNamespace("textures/item/cooked_cod.png")
  // From DR's server pack, so only drawn once DR's HUD has shown up
  val DASH: Identifier = Identifier.fromNamespaceAndPath("dungeonrealms", "textures/hud/dash.png")

  // The textures' own size, so each of their pixels shows whole at any GUI scale
  private const val ICON_SIZE = 16
  private const val GAP = 1
  // Icons get a shadow like the text's, down and right and a quarter as bright. It's drawn a pixel right, down, and
  // both, since a copy only down and right runs beside a thin diagonal stroke like the arrow's shaft with a gap.
  private const val SHADOW = 1
  private val SHADOW_OFFSETS = listOf(SHADOW to 0, 0 to SHADOW, SHADOW to SHADOW)
  private const val SHADOW_TINT = 0xFF3F3F3F.toInt()
  private const val OPAQUE = 0xFF000000.toInt()

  // The icon ending just above [bottom], with the text above it
  fun extractAbove(
    context: GuiGraphicsExtractor,
    font: Font,
    icon: Identifier,
    text: String,
    rgb: Int,
    xCenter: Int,
    bottom: Int,
  ) {
    val iconY = bottom - ICON_SIZE - SHADOW
    extract(context, font, icon, iconY, text, iconY - GAP - textHeight(font), rgb, xCenter)
  }

  // The icon from [top] down, with the text below it
  fun extractBelow(
    context: GuiGraphicsExtractor,
    font: Font,
    icon: Identifier,
    text: String,
    rgb: Int,
    xCenter: Int,
    top: Int,
  ) {
    extract(context, font, icon, top, text, top + ICON_SIZE + SHADOW + GAP, rgb, xCenter)
  }

  // How tall an icon and its text are together, from either way round
  fun height(font: Font) = ICON_SIZE + SHADOW + GAP + textHeight(font)

  // A sprite from the gui atlas, like a mob effect's icon, with the same shadow and no text. [size] is the sprite's
  // own, so its pixels show whole too.
  fun extractSprite(context: GuiGraphicsExtractor, sprite: Identifier, x: Int, y: Int, size: Int) {
    for ((dx, dy) in SHADOW_OFFSETS) {
      context.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x + dx, y + dy, size, size, SHADOW_TINT)
    }
    context.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, size, size, OPAQUE or 0xFFFFFF)
  }

  // A line's glyphs and their shadow, without the spacing under them
  private fun textHeight(font: Font) = font.lineHeight - 1

  private fun extract(
    context: GuiGraphicsExtractor,
    font: Font,
    icon: Identifier,
    iconY: Int,
    text: String,
    textY: Int,
    rgb: Int,
    xCenter: Int,
  ) {
    val iconX = xCenter - ICON_SIZE / 2
    for ((dx, dy) in SHADOW_OFFSETS) blitIcon(context, icon, iconX + dx, iconY + dy, SHADOW_TINT)
    blitIcon(context, icon, iconX, iconY, OPAQUE or 0xFFFFFF)

    val bold = Component.literal(text).withStyle(ChatFormatting.BOLD)
    context.text(font, bold, xCenter - font.width(bold) / 2, textY, OPAQUE or rgb, true)
  }

  private fun blitIcon(context: GuiGraphicsExtractor, icon: Identifier, x: Int, y: Int, tint: Int) {
    context.blit(RenderPipelines.GUI_TEXTURED, icon, x, y, 0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE, tint)
  }
}
