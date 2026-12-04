package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence

// The shadow under a nametag's text, closer to it than vanilla's
object NametagShadow {
  // Each glyph's colour at a quarter of its brightness, as vanilla's. It's opaque, so the health bar can't show through
  // it under the bar's number: text is drawn before custom geometry, and the bar fails the depth test behind a shadow
  // drawn first, which would leave whatever's behind the nametag showing through a see-through one.
  private const val BRIGHTNESS = 0.25f
  // In the text's pixels
  private const val OFFSET = 0.625f
  // Between the text and the bar behind it
  private const val Z = -0.005f

  // Only on the normal copy of a nametag. DR's see-through copy is drawn over it at the end, so the shadow shows once,
  // and only where the nametag isn't behind a wall. The normal copy is also the one DR keeps while the entity sneaks.
  // The colour is the one the text is drawn in, for glyphs without their own.
  @JvmStatic
  fun submit(
    collector: SubmitNodeCollector,
    poseStack: PoseStack,
    x: Float,
    y: Float,
    text: FormattedCharSequence,
    displayMode: Font.DisplayMode,
    lightCoords: Int,
    colour: Int,
  ) {
    if (displayMode != Font.DisplayMode.POLYGON_OFFSET) return

    val shadow = FormattedCharSequence { sink ->
      text.accept { index, style, codePoint ->
        val glyphColour = style.color?.value ?: colour
        sink.accept(index, style.withColor(ARGB.scaleRGB(glyphColour, BRIGHTNESS) and 0xFFFFFF).withoutShadow(), codePoint)
      }
    }
    poseStack.pushPose()
    poseStack.translate(OFFSET, OFFSET, Z)
    // Every glyph has its own colour now, so the colour the text is drawn in only makes it opaque
    collector.submitText(poseStack, x, y, shadow, false, displayMode, lightCoords, ARGB.opaque(0), 0, 0)
    poseStack.popPose()
  }
}
