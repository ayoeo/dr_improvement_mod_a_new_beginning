package com.twoandahalfdevs.dr_improvement.client

import com.mojang.renderpearl.api.pipeline.RenderPipeline
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import kotlin.math.min
import kotlin.math.roundToInt

object OverlayShader {
  // Mirror healthBarTop, healthBarHeight and healthBarWidth in overlay.fsh, in gui pixels, and the margin it narrows
  // the bar to on a very small gui
  private const val HEALTH_BAR_TOP = 13
  private const val HEALTH_BAR_HEIGHT = 14
  private const val HEALTH_BAR_WIDTH = 384
  private const val HEALTH_BAR_MARGIN = 8

  // Mirror energyArcReach and manaBarBottom in overlay.fsh, in gui pixels: how far above the crosshair the energy arcs
  // reach, and how far below it the mana bar under them ends
  const val ENERGY_ARC_REACH = 20.3f
  const val MANA_BAR_BOTTOM = 32.3f

  // Mirrors energyArcHalfWidth in overlay.fsh: how far either side of the crosshair the energy arcs reach, which is a
  // little past the mana bar's ends
  const val ENERGY_ARC_HALF_WIDTH = 31.9f

  private var pipeline: RenderPipeline? = null
  private var meterPipeline: RenderPipeline? = null
  private var initFailed = false

  // Whether the overlay's bars and meter are drawn, so DR's own can be hidden
  val isActive: Boolean get() = pipeline != null

  fun init() {
    if (pipeline != null || initFailed) return

    try {
      // First, so the overlay is only active with both
      meterPipeline = HudMeter.register()
      pipeline = RenderPipelines.register(
        RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
          .withLocation(Identifier.fromNamespaceAndPath("dr_improvement_mod", "overlay"))
          .withVertexShader(Identifier.fromNamespaceAndPath("dr_improvement_mod", "core/overlay"))
          .withFragmentShader(Identifier.fromNamespaceAndPath("dr_improvement_mod", "core/overlay"))
          .build()
      )
    } catch (e: Exception) {
      initFailed = true
      e.printStackTrace()
    }
  }

  @JvmStatic
  fun extract(context: GuiGraphicsExtractor) {
    val client = Minecraft.getInstance()
    client.player ?: return

    val pipe = pipeline ?: return

    if (client.gui.hud.isHidden) return

    context.fill(pipe, 0, 0, context.guiWidth(), context.guiHeight(), overlayDataColor())
    meterPipeline?.let {
      val barBottom = (HEALTH_BAR_TOP + HEALTH_BAR_HEIGHT).toFloat()
      HudMeter.extract(context, it, barBottom, healthBarHalfWidth(context), DrHud.buildup)
    }
    DrHud.health?.let { extractHealthNumber(context, client.font, it) }
  }

  // As overlay.fsh narrows it
  private fun healthBarHalfWidth(context: GuiGraphicsExtractor): Float =
    min(HEALTH_BAR_WIDTH, context.guiWidth() - 2 * HEALTH_BAR_MARGIN) / 2f

  // DR's number for the health bar it no longer draws, on the line above the bar where DR used to print hp. The number
  // is centred on the bar, with the unit after it.
  private fun extractHealthNumber(context: GuiGraphicsExtractor, font: Font, health: Int) {
    val number = health.toString()
    val x = (context.guiWidth() - font.width(number)) / 2
    val y = HEALTH_BAR_TOP - font.lineHeight - 1
    val colour = alignmentColor(DrHud.alignment)
    context.text(font, number, x, y, colour, true)
    context.text(font, " HP", x + font.width(number), y, colour, true)
  }

  private fun alignmentColor(alignment: Alignment?): Int = when (alignment) {
    Alignment.LAWFUL -> 0xFF55FF55
    Alignment.NEUTRAL -> 0xFFFFFF55
    Alignment.CHAOTIC -> 0xFFFF5555
    null -> 0xFFFFFFFF
  }.toInt()

  private fun overlayDataColor(): Int {
    val energy = percentByte(interpolatedEnergy())
    // As DR draws its bar, full until it's seen. DR lets vanilla health lag hp by seconds.
    val health = percentByte(DrHud.healthFill ?: 1f)
    val mana = percentByte(DrHud.mana)

    return (energy shl 16) or (health shl 8) or mana
  }

  private fun percentByte(value: Float): Int {
    return (value.coerceIn(0f, 1f) * 255f).roundToInt()
  }
}
