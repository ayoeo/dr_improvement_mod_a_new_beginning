package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.resources.Identifier
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.ceil
import kotlin.math.floor

// The elemental buildup meter under the overlay's health bar, in place of DR's, drawn as the meter under a nametag's
// bar is
object HudMeter {
  // In gui pixels
  private const val GAP = 1f
  private const val HEIGHT = 3f
  // In from each end of the bar. The bar's outline fades out over its outer 1.5 pixels, which leaves it looking 11
  // tall, as tall as a nametag's bar, so the meter ends the 3 further in that the nametag's does.
  private const val INSET = 4.5f

  // The gui's own pipeline with the bars' shader, which draws it as it draws the bar on a nametag's see-through copy:
  // without the world's light or fog
  fun register(): RenderPipeline = RenderPipelines.register(
    RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("dr_improvement_mod", "pipeline/hud_meter"))
      .withVertexShader(Capsules.SHADER)
      .withFragmentShader(Capsules.SHADER)
      .withShaderDefine("IS_SEE_THROUGH")
      .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
      .build()
  )

  // Under a bar centred across the screen, whose bottom and half width are in gui pixels
  fun extract(
    context: GuiGraphicsExtractor,
    pipeline: RenderPipeline,
    barBottom: Float,
    halfWidth: Float,
    buildup: List<Pair<Int, Float>>,
  ) {
    val spans = Capsules.meter(buildup)
    if (spans.isEmpty()) return

    val middle = context.guiWidth() / 2f
    val top = barBottom + GAP
    val pose = Matrix3x2f(context.pose())
    val scissor = context.scissorStack.peek()
    val reach = halfWidth - INSET
    val meter = Meter(pipeline, pose, middle - reach, top, middle + reach, top + HEIGHT, spans, scissor)
    context.guiRenderState.addGuiElement(meter)
  }

  private class Meter(
    private val renderPipeline: RenderPipeline,
    private val pose: Matrix3x2fc,
    private val x0: Float,
    private val y0: Float,
    private val x1: Float,
    private val y1: Float,
    private val spans: List<Capsules.Span>,
    private val scissor: ScreenRectangle?,
  ) : GuiElementRenderState {
    // As the gui bounds a filled rectangle, so what's drawn after it goes over it
    private val bounds: ScreenRectangle? = run {
      val left = floor(x0).toInt()
      val top = floor(y0).toInt()
      val rectangle = ScreenRectangle(left, top, ceil(x1).toInt() - left, ceil(y1).toInt() - top)
        .transformMaxBounds(pose)
      if (scissor != null) scissor.intersection(rectangle) else rectangle
    }

    override fun buildVertices(buffer: VertexConsumer) {
      Capsules.capsule(x0, y0, x1, y1, spans, 0xFF) { x, y, across, down, colour ->
        buffer.addVertexWith2DPose(pose, x, y).setUv(across, down).setColor(colour)
      }
    }

    override fun pipeline(): RenderPipeline = renderPipeline

    override fun textureSetup(): TextureSetup = TextureSetup.noTexture()

    override fun scissorArea(): ScreenRectangle? = scissor

    override fun bounds(): ScreenRectangle? = bounds
  }
}
