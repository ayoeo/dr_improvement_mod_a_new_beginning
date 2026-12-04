package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.renderpearl.api.buffers.GpuBufferSlice
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.textures.FilterMode
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.font.TextRenderable
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.Projection
import net.minecraft.client.renderer.ProjectionMatrixBuffer
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import org.joml.Matrix4f
import java.util.EnumMap
import java.util.IdentityHashMap
import java.util.function.Consumer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Draws DR's panels where the player put them. DR's shader places each glyph of its HUD from the colour code the glyph
// carries, and that still does the placing: a panel's glyphs are drawn as DR sent them, through copies of the GUI's
// text pipelines kept for that panel, and those draws get a projection shifted by how far the panel moved, which
// applies after the shader has placed them. The rest of the title draws as usual, with the panels blanked out of it.
object MovablePanels {
  private class Pipelines(val text: RenderPipeline, val grayscale: RenderPipeline)

  // A title with its panels blanked out of it, and each panel's piece of it alone
  private class Split(val rest: Component, val pieces: List<Piece>) {
    var lastFrame = 0L
  }

  private class Piece(val piece: PanelPiece, val text: FormattedCharSequence)

  // A white light level, as vanilla draws GUI glyphs
  private const val FULL_BRIGHT = 15728880
  // Titles change several times a second, so splits not used last frame are dropped once there are this many
  private const val SPLITS_KEPT = 32

  private val pipelines = EnumMap<HudPanel, Pipelines>(HudPanel::class.java)
  private val panelOfPipeline = HashMap<RenderPipeline, HudPanel>()

  // By the title component itself: a bar's title stays the same object until DR sends a new one
  private val splits = IdentityHashMap<Component, Split>()
  private var frame = 0L

  // This frame's: how far each panel drawn moved, where DR drew each, where the tab menu's book showed while editing,
  // and the panels to draw over the tab menu
  private val shifts = EnumMap<HudPanel, Pair<Int, Int>>(HudPanel::class.java)
  private val defaults = EnumMap<HudPanel, PanelRect>(HudPanel::class.java)
  private var tabMenu: PanelRect? = null
  private val tabMenuPieces = ArrayList<(GuiGraphicsExtractor) -> Unit>()

  private val projection = Projection()
  private val projectionBuffers = EnumMap<HudPanel, ProjectionMatrixBuffer>(HudPanel::class.java)
  private val projectionSlices = EnumMap<HudPanel, GpuBufferSlice>(HudPanel::class.java)

  // While the layout editor is open, every panel is drawn this way so it can show where they are, and the tab menu
  // can be held open to place panels in it
  var editing = false
  var holdingTabMenu = false

  fun init() {
    for (panel in HudPanel.entries) {
      val name = panel.name.lowercase()
      // As RenderPipelines builds GUI_TEXT and GUI_TEXT_GRAYSCALE
      val text = RenderPipelines.register(
        RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET).withLocation(id("pipeline/panel_text_$name")).build()
      )
      val grayscale = RenderPipelines.register(
        RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET)
          .withLocation(id("pipeline/panel_text_grayscale_$name"))
          .withShaderDefine("IS_GRAYSCALE")
          .build()
      )
      pipelines[panel] = Pipelines(text, grayscale)
      panelOfPipeline[text] = panel
      panelOfPipeline[grayscale] = panel
    }
  }

  @JvmStatic
  fun showsTabMenu(): Boolean = editing && holdingTabMenu

  // Where DR drew a panel this frame, before any move
  fun defaultRect(panel: HudPanel): PanelRect? = defaults[panel]

  // Where a panel drawn this frame shows, placed as it is now
  fun shownRect(panel: HudPanel): PanelRect? {
    val rect = defaults[panel] ?: return null
    val (width, height) = guiSize()
    val (dx, dy) = PanelLayout.shift(rect, ModConfig.settings.hudPanels[panel]?.placement, width, height)
    return rect.moved(dx.toFloat(), dy.toFloat())
  }

  // Where DR's tab menu showed this frame, while editing, or null while it's closed
  fun tabMenuRect(): PanelRect? = tabMenu

  // The size of the screen the GUI lays out on, exactly, as the shader measures it
  fun guiSize(): Pair<Float, Float> {
    val window = Minecraft.getInstance().window
    return window.width.toFloat() / window.guiScale to window.height.toFloat() / window.guiScale
  }

  // Before the HUD is extracted each frame
  @JvmStatic
  fun beginFrame() {
    frame++
    shifts.clear()
    defaults.clear()
    tabMenu = null
    tabMenuPieces.clear()
    if (splits.size > SPLITS_KEPT) splits.values.removeIf { it.lastFrame < frame - 1 }
  }

  // In place of a boss bar's title being drawn by [draw]
  @JvmStatic
  fun extractTitle(
    graphics: GuiGraphicsExtractor,
    font: Font,
    title: Component,
    x: Int,
    y: Int,
    color: Int,
    draw: Consumer<Component>,
  ) {
    val settings = ModConfig.settings.hudPanels
    if (!editing && settings.values.all { it.isDefault }) {
      draw.accept(title)
      return
    }

    val split = splits.getOrPut(title) { split(title, font) }
    split.lastFrame = frame
    draw.accept(split.rest)
    if (split.pieces.isEmpty()) return

    val (width, height) = guiSize()
    val pose = Matrix3x2f(graphics.pose())
    val outerScissor = graphics.scissorStack.peek()
    for ((panel, pieces) in split.pieces.groupBy { it.piece.panel }) {
      val placed = pieces.map { HudPanels.rect(it.piece, width, height) }.reduce(PanelRect::union)
      val panelSettings = settings[panel]
      val (dx, dy) = PanelLayout.shift(placed, panelSettings?.placement, width, height)
      shifts[panel] = dx to dy
      defaults[panel] = placed

      for (piece in pieces) {
        val scissor = scissorFor(piece.piece, dy, width, height, outerScissor)
        val extract = { target: GuiGraphicsExtractor ->
          extractPiece(target, font, piece.text, x, y, color, pose, scissor, panel)
        }
        if (panelSettings?.tabMenu == true) tabMenuPieces += extract else extract(graphics)
      }
    }
  }

  // As the tab list draws a line of its header at [x], which DR's shader draws the tab menu's book from
  @JvmStatic
  fun onTabHeaderLine(font: Font, text: FormattedCharSequence, x: Int) {
    if (!editing) return
    var left = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var top = Int.MAX_VALUE
    var bottom = Int.MIN_VALUE
    visitGlyphs(font, text, x) { glyph ->
      val code = glyph.style().color?.let { HudCode.decode(it.value) } ?: return@visitGlyphs
      if (code.anchor != HudCode.ANCHOR_TAB_BOOK) return@visitGlyphs
      left = min(left, glyph.left())
      right = max(right, glyph.right())
      top = min(top, code.line)
      bottom = max(bottom, code.line + code.height - 1)
    }
    if (left > right) return
    val book = HudPanels.book(left, right, top..bottom)
    tabMenu = tabMenu?.union(book) ?: book
  }

  // After the tab menu is extracted, which it only is while it's open
  @JvmStatic
  fun extractTabMenuPanels(graphics: GuiGraphicsExtractor) {
    if (tabMenuPieces.isEmpty()) return
    // Over the tab menu
    graphics.nextStratum()
    tabMenuPieces.forEach { it(graphics) }
    tabMenuPieces.clear()
  }

  // Before the GUI draws, with no render pass open to write the moved panels' projections during
  @JvmStatic
  fun uploadProjections() {
    projectionSlices.clear()
    if (shifts.values.all { it == 0 to 0 }) return

    // As GuiRenderer sets up the GUI's own
    val window = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState
    val width = window.width.toFloat() / window.guiScale
    val height = window.height.toFloat() / window.guiScale
    projection.setupOrtho(1000f, 11000f, width, height, true)
    val gui = projection.getMatrix(Matrix4f())
    for ((panel, shift) in shifts) {
      if (shift == 0 to 0) continue
      val buffer = projectionBuffers.getOrPut(panel) { ProjectionMatrixBuffer("dr_improvement_mod ${panel.name}") }
      val (dx, dy) = shift
      projectionSlices[panel] = buffer.getBuffer(Matrix4f(gui).translate(dx.toFloat(), dy.toFloat(), 0f))
    }
  }

  // The projection a draw through [pipeline] takes, or null for the GUI's own
  @JvmStatic
  fun projectionFor(pipeline: RenderPipeline): GpuBufferSlice? = panelOfPipeline[pipeline]?.let(projectionSlices::get)

  private fun split(title: Component, font: Font): Split {
    val glyphs = HudFont.glyphs
    val styled = HudTitles.runsOf(title)
    val runs = styled.map { it.run }
    val found = HudPanels.find(runs, glyphs) { index, codePoint ->
      font.width(FormattedText.of(Character.toString(codePoint), styled[index].style)).toFloat()
    }
    if (found.isEmpty()) return Split(title, emptyList())

    val inPanels = found.flatMapTo(HashSet()) { it.runs }
    val rest = HudTitles.blank(styled, styled.indices.map { drawnIf(it !in inPanels, glyphs) }, glyphs) ?: title
    val pieces = found.map { piece ->
      val alone = HudTitles.blank(styled, styled.indices.map { drawnIf(it in piece.runs, glyphs) }, glyphs) ?: title
      val text = alone.visualOrderText
      Piece(inked(piece, font, text), text)
    }
    return Split(rest, pieces)
  }

  // A piece measured across by what its glyphs draw, shadows and all, rather than by their advances, so it lines up
  // exactly: a bitmap glyph draws a pixel short of its advance, unless its shadow fills it
  private fun inked(piece: PanelPiece, font: Font, text: FormattedCharSequence): PanelPiece {
    var left = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    visitGlyphs(font, text, 0) { glyph ->
      left = min(left, glyph.left())
      right = max(right, glyph.right())
    }
    return if (left <= right) piece.copy(left = left, right = right) else piece
  }

  // With shadows, as boss bar titles and the tab list's header are drawn
  private fun visitGlyphs(font: Font, text: FormattedCharSequence, x: Int, visit: (TextRenderable.Styled) -> Unit) {
    font.prepareText(text, x.toFloat(), 0f, -1, true, false, 0).visit(object : Font.GlyphVisitor {
      override fun acceptGlyph(glyph: TextRenderable.Styled) = visit(glyph)
    })
  }

  // Which code points of a run to blank: none, or all it draws, keeping the spaces that place what comes after it
  private fun drawnIf(drawn: Boolean, glyphs: HudGlyphs): (Int) -> Boolean =
    if (drawn) { _ -> false } else { codePoint -> !glyphs.isSpace(codePoint) }

  // A section of a card is cut to its own rows, moved with it, as the card's background runs under every section
  private fun scissorFor(
    piece: PanelPiece,
    dy: Int,
    width: Float,
    height: Float,
    outer: ScreenRectangle?,
  ): ScreenRectangle? {
    if (!piece.clipped) return outer
    val (_, originY) = HudPanels.origin(piece.anchor, width, height)
    val top = originY.toInt() + piece.lines.first + dy
    val rows = ScreenRectangle(0, top, ceil(width).toInt(), piece.lines.last - piece.lines.first + 1)
    if (outer == null) return rows
    return outer.intersection(rows) ?: ScreenRectangle(0, 0, 0, 0)
  }

  // As the GUI prepares a text's glyphs, each into the current layer
  private fun extractPiece(
    graphics: GuiGraphicsExtractor,
    font: Font,
    text: FormattedCharSequence,
    x: Int,
    y: Int,
    color: Int,
    pose: Matrix3x2fc,
    scissor: ScreenRectangle?,
    panel: HudPanel,
  ) {
    val panelPipelines = pipelines[panel] ?: return
    // As GuiGraphicsExtractor.text draws a boss bar's title
    val prepared = font.prepareText(text, x.toFloat(), y.toFloat(), color, true, false, 0)
    prepared.visit(object : Font.GlyphVisitor {
      override fun acceptRenderable(renderable: TextRenderable) {
        val pipeline = pipelineFor(panelPipelines, renderable.guiPipeline())
        graphics.guiRenderState.addGlyphToCurrentLayer(PanelGlyph(pose, renderable, scissor, pipeline))
      }
    })
  }

  private fun pipelineFor(panelPipelines: Pipelines, pipeline: RenderPipeline): RenderPipeline = when {
    pipeline === RenderPipelines.GUI_TEXT -> panelPipelines.text
    pipeline === RenderPipelines.GUI_TEXT_GRAYSCALE -> panelPipelines.grayscale
    // Glyphs drawn some other way stay where DR puts them
    else -> pipeline
  }

  private fun id(path: String) = Identifier.fromNamespaceAndPath("dr_improvement_mod", path)

  // A glyph of a panel, as vanilla's GlyphRenderState draws one, but through the panel's pipeline
  private class PanelGlyph(
    private val pose: Matrix3x2fc,
    private val renderable: TextRenderable,
    private val scissor: ScreenRectangle?,
    private val pipeline: RenderPipeline,
  ) : GuiElementRenderState {
    override fun buildVertices(vertexConsumer: VertexConsumer) {
      renderable.render(Matrix4f().mul(pose), vertexConsumer, FULL_BRIGHT, true)
    }

    override fun pipeline(): RenderPipeline = pipeline

    override fun textureSetup(): TextureSetup = TextureSetup.singleTextureWithLightmap(
      renderable.textureView(),
      RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
    )

    override fun scissorArea(): ScreenRectangle? = scissor

    override fun bounds(): ScreenRectangle? = null
  }
}
