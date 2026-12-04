package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.Hud
import net.minecraft.core.Holder
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.player.Player
import kotlin.math.ceil
import kotlin.math.max

// The player's elemental debuffs in a column either side of the crosshair, on the same sides as on nametags, and
// slowness under the dash. Each has a spot of its own, so one coming or going never moves another.
object CrosshairEffects {
  // The effect icons' own size, so each of their pixels shows whole at any GUI scale
  const val ICON_SIZE = 18
  const val ICON_GAP = 2

  // Between the columns and the energy arcs
  const val SIDE_GAP = 4

  private val ROWS = max(Element.LEFT_SIDE.size, Element.RIGHT_SIDE.size)
  val COLUMN_HEIGHT = ROWS * ICON_SIZE + (ROWS - 1) * ICON_GAP

  data class Spot(val x: Int, val y: Int)

  // The top left of [element]'s icon. The columns are centred between the line of text above the crosshair, which ends
  // at [above], and the one below it, which starts at [below], so they sit beside the arcs and mana bar and clear of
  // both lines. Each side's elements go down in the order they go in from the outside on a nametag.
  fun elementSpot(element: Element, xCenter: Int, above: Int, below: Int): Spot {
    val leftRow = Element.LEFT_SIDE.indexOf(element)
    val row = if (leftRow >= 0) leftRow else Element.RIGHT_SIDE.indexOf(element)
    val reach = ceil(OverlayShader.ENERGY_ARC_HALF_WIDTH).toInt() + SIDE_GAP
    val x = if (leftRow >= 0) xCenter - reach - ICON_SIZE else xCenter + reach
    val top = (above + below - COLUMN_HEIGHT) / 2
    return Spot(x, top + row * (ICON_SIZE + ICON_GAP))
  }

  // [slownessTop] is the top of slowness's icon, which is centred under the dash
  fun extract(context: GuiGraphicsExtractor, player: Player, xCenter: Int, above: Int, below: Int, slownessTop: Int) {
    // DR gives you the effect each element's nametag icon stands for while you have that debuff
    for (element in Element.entries) {
      val effect = NametagEffects.effect(element.icon) ?: continue
      if (player.hasEffect(effect)) {
        val spot = elementSpot(element, xCenter, above, below)
        extractIcon(context, effect, spot.x, spot.y)
      }
    }

    if (player.hasEffect(MobEffects.SLOWNESS)) {
      extractIcon(context, MobEffects.SLOWNESS, xCenter - ICON_SIZE / 2, slownessTop)
    }
  }

  private fun extractIcon(context: GuiGraphicsExtractor, effect: Holder<MobEffect>, x: Int, y: Int) {
    HudIcons.extractSprite(context, Hud.getMobEffectSprite(effect), x, y, ICON_SIZE)
  }
}
