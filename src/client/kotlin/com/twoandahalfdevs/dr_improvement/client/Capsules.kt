package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.textures.FilterMode
import com.mojang.renderpearl.api.textures.GpuTexture
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// The mod's bars and meters are capsules, drawn by a shader that works out each one's edge and outline per pixel, so
// they're smooth at any size. Under a shader pack, the nametag's are drawn from textures of the same shape instead.
object Capsules {
  val SHADER: Identifier = Identifier.fromNamespaceAndPath("dr_improvement_mod", "core/nametag_bar")

  // DR's meter track
  private const val TRACK_COLOUR = 0x2A2A2A

  // The shader's outline, in text pixels
  private const val BORDER = 0.5f
  private const val BORDER_ALPHA = 0.75f

  // Texels across a texture's rounded end, and down it
  private const val TEXTURE_WIDTH = 64
  private const val TEXTURE_HEIGHT = 2 * TEXTURE_WIDTH

  private val textures = HashMap<Float, Identifier>()

  // A stretch of a capsule's width in one colour, from and to a share of it
  class Span(val from: Float, val to: Float, val colour: Int)

  // Adds a corner of a quad: where it's drawn, where it is in the capsule for the shader, and its colour
  fun interface Vertex {
    fun add(x: Float, y: Float, across: Float, down: Float, colour: Int)
  }

  // An elemental buildup meter: each element's share in its colour from the left, in the order given, then the empty
  // rest. Empty while nothing's built up, as DR leaves its meter out then.
  fun meter(buildup: List<Pair<Int, Float>>): List<Span> {
    val spans = ArrayList<Span>()
    var built = 0f
    for ((elementColour, share) in buildup) {
      spans += Span(built, built + share, elementColour)
      built += share
    }
    if (spans.isNotEmpty()) spans += Span(built, 1f, TRACK_COLOUR)
    return spans
  }

  // A quad for each span within each rounded end and the straight middle. Each corner carries where it is in the
  // capsule, in the same units it's drawn in, for the shader to work out the edge and outline from. That only
  // interpolates correctly within one of those parts. The outline is drawn over the ends of the outermost spans.
  fun capsule(x0: Float, y0: Float, x1: Float, y1: Float, spans: List<Span>, alpha: Int, vertex: Vertex) {
    val radius = (y1 - y0) / 2f
    val ends = listOf(x0 + radius, x1 - radius)
    for (span in spans) {
      val colour = (alpha shl 24) or span.colour
      val start = x0 + span.from.coerceIn(0f, 1f) * (x1 - x0)
      val end = x0 + span.to.coerceIn(0f, 1f) * (x1 - x0)
      if (start >= end) continue

      val xs = listOf(start) + ends.filter { it > start && it < end } + end
      for ((left, right) in xs.zipWithNext()) {
        // Which part of the capsule the quad is in, by its middle, so both its edges are measured within that part
        val part = (left + right) / 2f
        val acrossLeft = intoEnd(left, part, x0, x1, radius)
        val acrossRight = intoEnd(right, part, x0, x1, radius)
        vertex.add(left, y0, acrossLeft, -radius, colour)
        vertex.add(left, y1, acrossLeft, radius, colour)
        vertex.add(right, y1, acrossRight, radius, colour)
        vertex.add(right, y0, acrossRight, -radius, colour)
      }
    }
  }

  // How far into a rounded end x is, from 0 where the straight middle meets it to the radius at its tip
  private fun intoEnd(x: Float, part: Float, x0: Float, x1: Float, radius: Float): Float = when {
    part < x0 + radius -> x0 + radius - x
    part > x1 - radius -> x - (x1 - radius)
    else -> 0f
  }

  // A texture for capsules of each height. The outline is the same width on all of them, so each height looks
  // different.
  fun createTextures(heights: Collection<Float>) {
    val textureManager = Minecraft.getInstance().textureManager
    for (height in heights.distinct()) {
      val id = Identifier.fromNamespaceAndPath("dr_improvement_mod", "capsule/$height")
      textureManager.register(id, CapsuleTexture(height))
      textures[height] = id
    }
  }

  fun texture(height: Float): Identifier = textures.getValue(height)

  // Where a corner of a capsule of [height] is in its texture, from where it is in the capsule
  fun textureU(across: Float, height: Float) = across / (height / 2f)
  fun textureV(down: Float, height: Float) = down / height + 0.5f

  // A point of the capsule as nametag_bar.fsh draws it in white: the shading and outline in grey, and how much of the
  // pixel it covers in alpha. The point is how far into a rounded end and down from the middle it is, and [pixel] is
  // how many text pixels the pixel covers, all as the shader has them.
  private fun shape(across: Float, down: Float, radius: Float, pixel: Float): Int {
    val outside = hypot(across, down) - radius
    val fill = (0.5f - (outside + BORDER) / pixel).coerceIn(0f, 1f)
    val edge = (-outside / max(BORDER, pixel)).coerceIn(0f, 1f)
    val alpha = BORDER_ALPHA + (1f - BORDER_ALPHA) * fill
    val grey = shade((down / (radius - BORDER)).coerceIn(-1f, 1f)) * fill / alpha
    return ARGB.colorFromFloat(alpha * edge, grey, grey, grey)
  }

  private fun shade(down: Float): Float {
    val t = down * 0.5f + 0.5f
    val highlight = (t - 0.2f) / 0.1f
    return min(1f, 0.97f - 0.27f * t + 0.06f * exp(-highlight * highlight))
  }

  // One rounded end of a capsule, from where it meets the straight middle to its tip, and from its top to its bottom.
  // The middle is drawn from the first column. A text pipeline multiplies it by the vertex colour, as the shader does.
  // Each mip level is worked out at its own size rather than shrunk from the one above, so its edge is a texel soft, as
  // the shader's is a pixel soft on screen.
  private class CapsuleTexture(height: Float) : AbstractTexture() {
    init {
      val device = RenderSystem.getDevice()
      // Down to a texel across: a level's size is the texture's halved without stopping at 1, so the narrower side sets
      // how many there can be
      val levels = Integer.numberOfTrailingZeros(TEXTURE_WIDTH) + 1
      val texture = device.createTexture(
        "dr_improvement_mod capsule $height",
        GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_TEXTURE_BINDING,
        GpuFormat.RGBA8_UNORM,
        TEXTURE_WIDTH,
        TEXTURE_HEIGHT,
        1,
        levels,
      )
      this.texture = texture
      textureView = device.createTextureView(texture)
      sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true)

      val radius = height / 2f
      val encoder = device.createCommandEncoder()
      for (level in 0 until levels) {
        val width = texture.getWidth(level)
        val rows = texture.getHeight(level)
        val texelAcross = radius / width
        val texelDown = height / rows
        NativeImage(width, rows, false).use { image ->
          for (y in 0 until rows) {
            for (x in 0 until width) {
              val across = (x + 0.5f) * texelAcross
              val down = (y + 0.5f) * texelDown - radius
              image.setPixel(x, y, shape(across, down, radius, max(texelAcross, texelDown)))
            }
          }
          encoder.writeToTexture(texture, image, level, 0, 0, 0)
        }
      }
    }
  }
}
