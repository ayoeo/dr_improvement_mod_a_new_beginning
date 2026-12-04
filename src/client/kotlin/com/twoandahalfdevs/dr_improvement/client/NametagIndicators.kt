package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.Hud
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.Holder
import net.minecraft.data.AtlasIds
import net.minecraft.resources.Identifier
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player

// Carries a nametag's indicator row from extracting its render state to drawing it, and whether a text display is a
// nametag at all
interface NametagIndicatorHolder {
  fun getDrIsNametag(): Boolean
  fun setDrIsNametag(isNametag: Boolean)
  fun getDrIndicatorRow(): NametagIndicators.Row?
  fun setDrIndicatorRow(row: NametagIndicators.Row?)
  fun getDrReservesIndicatorRow(): Boolean
  fun setDrReservesIndicatorRow(reserves: Boolean)
  fun getDrBarLook(): NametagBars.Look
  fun setDrBarLook(look: NametagBars.Look)
}

// A row under DR's nametag, below its last bar. The nametag moves up to make room, so the row sits where the bottom of
// the nametag used to be. The active elements line up on either side of the middle.
object NametagIndicators {
  class Row(val elements: Int)

  // In the nametag's text pixels, where a line of text is 9 tall plus 1 between lines. Effect tiles are a line tall,
  // with the same gap between them.
  const val SLOT = 9f
  const val SLOT_GAP = 1f
  private const val LINE_HEIGHT = 10
  private const val ROW_MARGIN = 1f

  // How far the nametag moves up
  const val ROW_GAP = ROW_MARGIN + SLOT

  // The HUD draws a 24 pixel frame with an 18 pixel icon in it
  private const val ICON_INSET = SLOT * 3f / 24f
  private val EFFECT_FRAME = Identifier.withDefaultNamespace("hud/effect_background")

  // Every nametag on something that can get indicators keeps the room, so the name doesn't jump up when the first
  // one appears
  @JvmStatic
  fun reservesRow(vehicle: Entity?): Boolean {
    if (vehicle !is LivingEntity || (vehicle is Player && PlayerNametags.isNpc(vehicle))) return false
    return ModConfig.settings.elementIndicators
  }

  // [elements] are the elemental debuffs DR shows on the nametag's bar, a bit per element
  @JvmStatic
  fun rowFor(vehicle: Entity?, elements: Int): Row? {
    if (elements == 0 || !reservesRow(vehicle)) return null
    return Row(elements)
  }

  // Draws with the same see-through mode and opacity as the nametag copy it's on, so it shows through walls exactly
  // when the name does. The pose is at the top left of the nametag's text.
  @JvmStatic
  fun submit(
    row: Row,
    text: Display.TextDisplay.TextRenderState,
    lines: Display.TextDisplay.CachedInfo,
    barLook: NametagBars.Look,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    lightCoords: Int,
    interpolationProgress: Float,
  ) {
    val flags = text.flags().toInt()
    val displayMode = if (flags and 2 != 0) Font.DisplayMode.SEE_THROUGH else Font.DisplayMode.POLYGON_OFFSET
    val alpha = (text.textOpacity().get(interpolationProgress) and 0xFF) shl 24

    // Where each side's elements start, out from the middle
    val inner = SLOT_GAP / 2f

    // The active ones on each side sit next to the middle in the side's order, so if all three are active, the first is
    // at the outside edge
    val tiles = ArrayList<Pair<Holder<MobEffect>, Float>>()
    for ((i, element) in Element.RIGHT_SIDE.filter { row.elements and (1 shl it.ordinal) != 0 }.asReversed().withIndex()) {
      NametagEffects.effect(element.icon)?.let { tiles.add(it to inner + i * (SLOT + SLOT_GAP)) }
    }
    for ((i, element) in Element.LEFT_SIDE.filter { row.elements and (1 shl it.ordinal) != 0 }.asReversed().withIndex()) {
      NametagEffects.effect(element.icon)?.let { tiles.add(it to -inner - SLOT - i * (SLOT + SLOT_GAP)) }
    }

    // The nametag measures its text this way too, without the spacing after the last line, and with the room its bars
    // take
    val textHeight = lines.lines().size * LINE_HEIGHT - 1 + NametagBars.extraHeight(lines, barLook)
    poseStack.pushPose()
    poseStack.translate(lines.width() / 2f, textHeight + ROW_MARGIN, 0f)

    if (tiles.isNotEmpty()) {
      submitEffectTiles(tiles, 0f, poseStack, collector, displayMode, alpha, lightCoords)
    }

    poseStack.popPose()
  }

  // The HUD's effect tiles: the effect's icon in its square frame. They're drawn with the text pipelines a nametag
  // uses, so they show through walls the same way, with the frame just behind the icon like a text background.
  // Each tile is an effect and the x of its left edge, and all are a line tall from [top]. [alpha] is the nametag copy's
  // opacity, shifted into place for a colour.
  fun submitEffectTiles(
    tiles: List<Pair<Holder<MobEffect>, Float>>,
    top: Float,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    displayMode: Font.DisplayMode,
    alpha: Int,
    lightCoords: Int,
  ) {
    val atlas = Minecraft.getInstance().atlasManager.getAtlasOrThrow(AtlasIds.GUI)
    val renderType = when (displayMode) {
      Font.DisplayMode.SEE_THROUGH -> RenderTypes.textSeeThrough(atlas.location())
      Font.DisplayMode.POLYGON_OFFSET -> RenderTypes.textPolygonOffset(atlas.location())
      Font.DisplayMode.NORMAL -> RenderTypes.text(atlas.location())
    }
    val frame = atlas.getSprite(EFFECT_FRAME)
    val color = alpha or 0xFFFFFF

    collector.submitCustomGeometry(poseStack, renderType) { pose, buffer ->
      for ((effect, x) in tiles) {
        tile(buffer, pose, frame, x, top, x + SLOT, top + SLOT, -0.01f, color, lightCoords)
        val icon = atlas.getSprite(Hud.getMobEffectSprite(effect))
        tile(buffer, pose, icon, x + ICON_INSET, top + ICON_INSET, x + SLOT - ICON_INSET, top + SLOT - ICON_INSET, 0f, color, lightCoords)
      }
    }
  }

  private fun tile(
    buffer: VertexConsumer,
    pose: PoseStack.Pose,
    sprite: TextureAtlasSprite,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    z: Float,
    color: Int,
    lightCoords: Int,
  ) {
    buffer.addVertex(pose, x0, y0, z).setUv(sprite.u0, sprite.v0).setColor(color).setLight(lightCoords)
    buffer.addVertex(pose, x0, y1, z).setUv(sprite.u0, sprite.v1).setColor(color).setLight(lightCoords)
    buffer.addVertex(pose, x1, y1, z).setUv(sprite.u1, sprite.v1).setColor(color).setLight(lightCoords)
    buffer.addVertex(pose, x1, y0, z).setUv(sprite.u1, sprite.v0).setColor(color).setLight(lightCoords)
  }
}
