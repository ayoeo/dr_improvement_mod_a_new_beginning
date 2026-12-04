package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.renderpearl.api.pipeline.BlendFunction
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.CompareOp
import com.mojang.renderpearl.api.pipeline.DepthStencilState
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.twoandahalfdevs.dr_improvement.client.Capsules.Span
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.BindGroupLayouts
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState
import net.minecraft.client.renderer.oit.OitPipelineSet
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.core.Holder
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

// What a nametag's bar last showed of max hp, kept on the text display for when the guard hides the health under it
interface NametagMaxHealthHolder {
  fun getDrMaxHealth(): Float?
  fun setDrMaxHealth(maxHealth: Float)
}

// The mod's health bar in place of DR's under a nametag: health, guard and overhealth from the left over the empty
// rest, with the hp in the middle. DR's buildup meter runs under it and its effect icons sit either side.
object NametagBars {
  // In the nametag's text pixels, where a line of text is 9 tall plus 1 between lines, and down is positive
  private const val LINE_HEIGHT = 10
  private const val LINE_SPACING = 1f

  // The bar's outside edge is a capsule, and the shader draws its outline just inside
  private const val WIDTH = 90

  // The buildup meter runs under the bar, short of its ends
  private const val METER_GAP = 0.5f
  private const val METER_HEIGHT = 2.5f

  private const val ICON_GAP = 2

  // How a bar is drawn. A monster's is see-through, and thin while its hp is hidden, as the number needs a taller bar.
  enum class Look(val height: Float, val meterInset: Float, val showsHp: Boolean, val opacity: Float) {
    PLAYER(11f, 3f, true, 1f),
    MONSTER(11f, 3f, true, 0.6f),
    THIN_MONSTER(5f, 1.5f, false, 0.6f);

    // The bar is at the top of its line, or low enough for the effect tiles either side, centred on it, to fit
    val top = max(0f, (NametagIndicators.SLOT - height) / 2f)
    val tileTop = top + (height - NametagIndicators.SLOT) / 2f

    // Where the number and DR's own icons are drawn from, to centre them on the bar. The digits are 7 tall, and the
    // icons are 9 tall from a pixel higher, so both have their middle 3.5 below where they're drawn.
    val textTop = top + height / 2f - 3.5f

    // A bar's line is taller than a line of text, to fit the bar and the meter under it. The meter's room is kept
    // while it's hidden, so the nametag doesn't jump when it shows.
    val extraHeight = top + height + METER_GAP + METER_HEIGHT + LINE_SPACING - LINE_HEIGHT
  }

  // Behind the text and its shadow, as vanilla draws a text background
  private const val BAR_Z = -0.01f
  // The see-through copy's bar is in front of the normal copy's bar and number, so it fails the depth test wherever
  // they're drawn
  private const val HIDDEN_Z = 0.1f

  // Health and empty as the mod's own bar at the top of the screen, overhealth as a golden absorption heart, and guard
  // as DR's purple. The shader shades them darker towards the bottom.
  private const val HEALTH_COLOUR = 0x00BF99
  private const val EMPTY_COLOUR = 0xCC0033
  private const val GUARD_COLOUR = 0xAA00AA
  private const val OVERHEALTH_COLOUR = 0xF0A030

  // The shader works out each capsule's edge per pixel, so it's smooth at any distance. Otherwise the bar is drawn as
  // vanilla draws a nametag's text: with the lightmap and fog and a depth bias, or without them on the see-through
  // copy.
  private val SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
    .withVertexShader(Capsules.SHADER)
    .withFragmentShader(Capsules.SHADER)
    .withDepthStencilState(DepthStencilState.DEFAULT)
    .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
    .withPrimitiveTopology(PrimitiveTopology.QUADS)
    .buildSnippet()

  private val WORLD_SNIPPET = RenderPipeline.builder(SNIPPET)
    .withBindGroupLayout(BindGroupLayouts.FOG)
    .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
    .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR)
    .buildSnippet()

  // The see-through copy's bar shows only where something is in front of it, so wherever the copies overlap, only one
  // bar is drawn. Depth is reversed, so that's where it's less than what's already drawn. With improved transparency
  // on, all translucent custom geometry is drawn order independently, which needs pipelines of its own, and those
  // draw it everywhere, like the see-through copy's text.
  private val HIDDEN: RenderType = RenderType.create(
    "dr_improvement_mod_nametag_bar_hidden",
    RenderSetup.builder(
      RenderPipelines.register(
        RenderPipeline.builder(SNIPPET)
          .withLocation(Identifier.fromNamespaceAndPath("dr_improvement_mod", "pipeline/nametag_bar_hidden"))
          .withShaderDefine("IS_SEE_THROUGH")
          .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
          .withDepthStencilState(DepthStencilState(CompareOp.LESS_THAN, false))
          .build()
      )
    )
      .setOitPipelines(
        RenderPipelines.register(
          OitPipelineSet.builder(
            "dr_improvement_mod_nametag_bar_see_through",
            RenderPipeline.builder(SNIPPET).withShaderDefine("IS_SEE_THROUGH"),
          ).withoutDepthTest().build()
        )
      )
      .createRenderSetup(),
  )

  private val POLYGON_OFFSET: RenderType = RenderType.create(
    "dr_improvement_mod_nametag_bar_polygon_offset",
    RenderSetup.builder(
      RenderPipelines.register(
        RenderPipeline.builder(WORLD_SNIPPET)
          .withLocation(Identifier.fromNamespaceAndPath("dr_improvement_mod", "pipeline/nametag_bar_polygon_offset"))
          .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
          .withDepthStencilState(DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true, 1f, 10f))
          .build()
      )
    )
      .setOitPipelines(
        RenderPipelines.register(
          OitPipelineSet.builder("dr_improvement_mod_nametag_bar", RenderPipeline.builder(WORLD_SNIPPET)).build()
        )
      )
      .useLightmap()
      .sortOnUpload()
      .createRenderSetup(),
  )

  // Registers the pipelines while the client starts, so they're compiled with the game's own. The textures need the GPU,
  // so they're made once the client has started.
  fun init() {
    ClientLifecycleEvents.CLIENT_STARTED.register {
      Capsules.createTextures(Look.entries.map { it.height } + METER_HEIGHT)
    }
  }

  class Bar(
    val hp: Int?,
    val stops: NametagBarStops,
    val buildup: List<Pair<Int, Float>>,
    // DR's effect icons either side: buffs on the left and debuffs on the right
    val left: List<Pair<Style, Int>>,
    val right: List<Pair<Style, Int>>,
    // The elemental debuffs among DR's icons, a bit per element, for the row under the nametag
    val elements: Int,
  ) {
    val leftWidth = iconsWidth(left.size)
    val rightWidth = iconsWidth(right.size)
  }

  // Stands in for DR's bar in the nametag's layout and carries what it shows to where it's drawn. It draws nothing
  // itself.
  class BarLine(val bar: Bar) : FormattedCharSequence {
    override fun accept(sink: FormattedCharSink) = true
  }

  // The nametag's lines with DR's bar swapped for a stand-in as wide as the mod's bar and the icons either side. The
  // text display caches the result until its text changes.
  @JvmStatic
  fun swapBarLine(info: Display.TextDisplay.CachedInfo, holder: NametagMaxHealthHolder): Display.TextDisplay.CachedInfo {
    var swapped = false
    val lines = info.lines().map { line ->
      val reading = NametagBarReader.read(glyphs(line.contents())) { it.color?.value } ?: return@map line
      NametagBarReader.maxHealth(reading)?.let(holder::setDrMaxHealth)
      val fill = NametagBarReader.fill(reading, holder.getDrMaxHealth())

      val elements = NametagBarReader.elements(reading.right).fold(0) { mask, element -> mask or (1 shl element.ordinal) }
      // The elements leave the bar's side while the row under the nametag shows them
      val right = if (ModConfig.settings.elementIndicators) reading.right.filter { Element.of(it.second) == null } else reading.right
      val bar = Bar(reading.hp, NametagBarReader.stops(fill), reading.buildup, reading.left, right, elements)
      swapped = true
      Display.TextDisplay.CachedLine(BarLine(bar), lineWidth(bar))
    }
    if (!swapped) return info
    return Display.TextDisplay.CachedInfo(lines, lines.maxOf { it.width() })
  }

  // The elemental debuffs on the nametag's bar, a bit per element
  @JvmStatic
  fun elements(info: Display.TextDisplay.CachedInfo?): Int =
    info?.lines()?.firstNotNullOfOrNull { (it.contents() as? BarLine)?.bar?.elements } ?: 0

  // Worked out each frame rather than kept with the nametag's lines, so it follows the setting
  @JvmStatic
  fun lookFor(vehicle: Entity?): Look = when {
    vehicle !is LivingEntity || vehicle is Player -> Look.PLAYER
    ModConfig.settings.showMonsterHealth -> Look.MONSTER
    else -> Look.THIN_MONSTER
  }

  // How much further down than vanilla's layout a line goes, for the extra room the bars above it take
  @JvmStatic
  fun extraAbove(info: Display.TextDisplay.CachedInfo, line: Display.TextDisplay.CachedLine, look: Look): Float =
    info.lines().takeWhile { it !== line }.count { it.contents() is BarLine } * look.extraHeight

  // How much taller than vanilla's layout the nametag is, for its bars
  @JvmStatic
  fun extraHeight(info: Display.TextDisplay.CachedInfo, look: Look): Float =
    info.lines().count { it.contents() is BarLine } * look.extraHeight

  // Where vanilla puts a line of a text display, from the left of its widest line
  fun lineX(info: Display.TextDisplay.CachedInfo, line: Display.TextDisplay.CachedLine, flags: Byte): Float =
    when (Display.TextDisplay.getAlign(flags)) {
      Display.TextDisplay.Align.LEFT -> 0f
      Display.TextDisplay.Align.RIGHT -> (info.width() - line.width()).toFloat()
      Display.TextDisplay.Align.CENTER -> info.width() / 2f - line.width() / 2f
    }

  // Draws with the same see-through mode and opacity as the nametag copy it's on, so it shows through walls exactly
  // when the name does. The pose is at the top left of the nametag's text.
  @JvmStatic
  fun submit(
    state: TextDisplayEntityRenderState,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    lightCoords: Int,
    interpolationProgress: Float,
    font: Font,
  ) {
    val text = state.textRenderState ?: return
    val info = state.cachedInfo ?: return
    val look = (state as NametagIndicatorHolder).getDrBarLook()
    val flags = text.flags()
    val displayMode = if (flags.toInt() and 2 != 0) Font.DisplayMode.SEE_THROUGH else Font.DisplayMode.POLYGON_OFFSET
    val shadow = flags.toInt() and 1 != 0
    val alpha = text.textOpacity().get(interpolationProgress) and 0xFF

    for ((index, line) in info.lines().withIndex()) {
      val bar = (line.contents() as? BarLine)?.bar ?: continue
      val top = index * LINE_HEIGHT + extraAbove(info, line, look)
      val side = max(bar.leftWidth, bar.rightWidth)
      val x = lineX(info, line, flags) + if (side > 0) side + ICON_GAP else 0

      val barAlpha = (alpha * look.opacity).roundToInt()
      submitShape(bar, look, x, top, poseStack, collector, displayMode, barAlpha, lightCoords)

      val leftX = x - ICON_GAP - bar.leftWidth
      val rightX = x + WIDTH + ICON_GAP
      submitIcons(bar.left, look, leftX, top, poseStack, collector, displayMode, shadow, alpha, lightCoords)
      submitIcons(bar.right, look, rightX, top, poseStack, collector, displayMode, shadow, alpha, lightCoords)
      if (look.showsHp) {
        bar.hp?.let { submitNumber(it, x, top + look.textTop, poseStack, collector, displayMode, lightCoords, font) }
      }
    }
  }

  // DR's effect icons as the HUD's effect tiles, like the elements under the nametag, from [x] rightwards. An icon the
  // mod doesn't know keeps DR's look.
  private fun submitIcons(
    icons: List<Pair<Style, Int>>,
    look: Look,
    x: Float,
    top: Float,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    displayMode: Font.DisplayMode,
    shadow: Boolean,
    alpha: Int,
    lightCoords: Int,
  ) {
    val tiles = ArrayList<Pair<Holder<MobEffect>, Float>>()
    for ((index, icon) in icons.withIndex()) {
      val iconX = x + index * (NametagIndicators.SLOT + NametagIndicators.SLOT_GAP)
      val effect = NametagEffects.effect(icon.second)
      if (effect != null) {
        tiles += effect to iconX
      } else {
        val glyph = sequence(listOf(icon))
        collector.submitText(poseStack, iconX, top + look.textTop, glyph, shadow, displayMode, lightCoords, (alpha shl 24) or 0xFFFFFF, 0, 0)
      }
    }
    if (tiles.isNotEmpty()) {
      NametagIndicators.submitEffectTiles(tiles, top + look.tileTop, poseStack, collector, displayMode, alpha shl 24, lightCoords)
    }
  }

  // The nametag's own text size, and opaque white in both copies
  private fun submitNumber(
    hp: Int,
    x: Float,
    numberY: Float,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    displayMode: Font.DisplayMode,
    lightCoords: Int,
    font: Font,
  ) {
    val text = Component.literal(hp.toString()).visualOrderText
    // A glyph advances a pixel past its width
    val numberX = x + (WIDTH - (font.width(text) - 1)) / 2f
    val white = 0xFFFFFFFF.toInt()
    NametagShadow.submit(collector, poseStack, numberX, numberY, text, displayMode, lightCoords, white)
    collector.submitText(poseStack, numberX, numberY, text, false, displayMode, lightCoords, white, 0, 0)
  }

  // A tile for each icon, with a gap between them
  private fun iconsWidth(count: Int): Int =
    if (count == 0) 0 else ceil(count * (NametagIndicators.SLOT + NametagIndicators.SLOT_GAP) - NametagIndicators.SLOT_GAP).toInt()

  private fun lineWidth(bar: Bar): Int {
    val side = max(bar.leftWidth, bar.rightWidth)
    // Both sides as wide as the wider one, so the bar stays centred under the name
    return if (side > 0) WIDTH + 2 * (side + ICON_GAP) else WIDTH
  }

  // The bar and the buildup meter, drawn as vanilla draws a nametag's text so they show through walls the same way
  private fun submitShape(
    bar: Bar,
    look: Look,
    x: Float,
    lineTop: Float,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    displayMode: Font.DisplayMode,
    alpha: Int,
    lightCoords: Int,
  ) {
    // Text displays only draw see-through or with a depth bias
    val seeThrough = displayMode == Font.DisplayMode.SEE_THROUGH

    val stops = bar.stops
    val fill = listOf(
      Span(0f, stops.health, HEALTH_COLOUR),
      Span(stops.health, stops.guard, GUARD_COLOUR),
      Span(stops.guard, stops.overhealth, OVERHEALTH_COLOUR),
      Span(stops.overhealth, 1f, EMPTY_COLOUR),
    )
    val meter = Capsules.meter(bar.buildup)
    val top = lineTop + look.top
    val meterY = top + look.height + METER_GAP
    val inset = look.meterInset

    if (ShaderPacks.inUse()) {
      submitTextured(x, top, x + WIDTH, look.height, fill, alpha, seeThrough, poseStack, collector, lightCoords)
      if (meter.isNotEmpty()) {
        submitTextured(x + inset, meterY, x + WIDTH - inset, METER_HEIGHT, meter, alpha, seeThrough, poseStack, collector, lightCoords)
      }
      return
    }

    val renderType = if (seeThrough) HIDDEN else POLYGON_OFFSET
    val z = if (seeThrough) HIDDEN_Z else BAR_Z
    collector.submitCustomGeometry(poseStack, renderType) { pose, buffer ->
      val vertex = Capsules.Vertex { vertexX, vertexY, across, down, colour ->
        buffer.addVertex(pose, vertexX, vertexY, z).setUv(across, down).setColor(colour).setLight(lightCoords)
      }
      Capsules.capsule(x, top, x + WIDTH, top + look.height, fill, alpha, vertex)
      if (meter.isNotEmpty()) {
        Capsules.capsule(x + inset, meterY, x + WIDTH - inset, meterY + METER_HEIGHT, meter, alpha, vertex)
      }
    }
  }

  // A capsule drawn from a texture of its shape with vanilla's text pipelines, which a shader pack swaps for its own
  // text program, so the pack lights it like the text around it. The see-through copy's has no depth test, so both
  // copies draw it everywhere, as with the name itself. It still goes under the see-through copy's number, as
  // see-through text is drawn after everything else.
  // The height is one of the textures' exactly, rather than worked out from where the capsule is
  private fun submitTextured(
    x0: Float,
    top: Float,
    x1: Float,
    height: Float,
    spans: List<Span>,
    alpha: Int,
    seeThrough: Boolean,
    poseStack: PoseStack,
    collector: SubmitNodeCollector,
    lightCoords: Int,
  ) {
    val texture = Capsules.texture(height)
    val renderType = if (seeThrough) RenderTypes.textSeeThrough(texture) else RenderTypes.textPolygonOffset(texture)
    collector.submitCustomGeometry(poseStack, renderType) { pose, buffer ->
      Capsules.capsule(x0, top, x1, top + height, spans, alpha) { x, y, across, down, colour ->
        buffer.addVertex(pose, x, y, BAR_Z)
          .setUv(Capsules.textureU(across, height), Capsules.textureV(down, height))
          .setColor(colour)
          .setLight(lightCoords)
      }
    }
  }

  private fun glyphs(line: FormattedCharSequence): List<Pair<Style, Int>> {
    val glyphs = ArrayList<Pair<Style, Int>>()
    line.accept { _, style, codePoint ->
      glyphs += style to codePoint
      true
    }
    return glyphs
  }

  private fun sequence(glyphs: List<Pair<Style, Int>>) = FormattedCharSequence { sink ->
    glyphs.withIndex().all { (index, glyph) -> sink.accept(index, glyph.first, glyph.second) }
  }
}
