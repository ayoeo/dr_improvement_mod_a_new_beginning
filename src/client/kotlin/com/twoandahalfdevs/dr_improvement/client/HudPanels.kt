package com.twoandahalfdevs.dr_improvement.client

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// The panels DR draws down the sides of the screen, which the player can move about
enum class HudPanel(val label: String) {
  PARTY("Party"),
  OBJECTIVES("Objectives"),
  HOT_ZONE("Hot zone"),
  ELITE("Elite progress"),
}

// A rectangle on the screen, in gui pixels
data class PanelRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
  fun moved(dx: Float, dy: Float) = PanelRect(left + dx, top + dy, right + dx, bottom + dy)

  fun union(other: PanelRect) =
    PanelRect(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

  fun contains(x: Double, y: Double) = x >= left && x < right && y >= top && y < bottom
}

// One panel's share of a title: the runs that draw it, on [anchor]. [lines] are the rows it takes from the anchor's
// origin, and [left] and [right] the pen positions either side of what it draws, from the title's start (MovablePanels
// narrows them to where its glyphs draw). A panel that's a section of a card is [clipped] to its lines, as the card's
// background runs under every section.
data class PanelPiece(
  val panel: HudPanel,
  val anchor: Int,
  val runs: Set<Int>,
  val lines: IntRange,
  val left: Float,
  val right: Float,
  val clipped: Boolean,
)

object HudPanels {
  // Mirror PARTY_ORIGIN, OBJECTIVES_MARGIN, the 128 the objectives anchor takes off each line and BOOK_TOP in the DR
  // pack's text.vsh
  private const val PARTY_ORIGIN = 4f
  private const val OBJECTIVES_MARGIN = 2f
  private const val OBJECTIVES_OFFSET = 128
  private const val BOOK_TOP = 30f

  // The panels a title draws. [advance] is how far a code point of the run at an index moves the pen.
  fun find(runs: List<HudRun>, glyphs: HudGlyphs, advance: (Int, Int) -> Float): List<PanelPiece> {
    val reaches = reaches(runs, glyphs, advance)
    val party = runs.indices.filter { runs[it].code?.anchor == HudCode.ANCHOR_PARTY }
    val partyPiece = piece(HudPanel.PARTY, HudCode.ANCHOR_PARTY, party, null, runs, reaches)
    return listOfNotNull(partyPiece) + cards(runs, glyphs, reaches)
  }

  // Where DR's shader draws a piece on a screen of this size, as DR places it. Titles carrying the HUD have no width,
  // so they start at the screen's centre column, which the shader measures each line from.
  fun rect(piece: PanelPiece, guiWidth: Float, guiHeight: Float): PanelRect {
    val (x, y) = origin(piece.anchor, guiWidth, guiHeight)
    return PanelRect(x + piece.left, y + piece.lines.first, x + piece.right, y + piece.lines.last + 1f)
  }

  // Where the shader places line 0 of an anchor from
  fun origin(anchor: Int, guiWidth: Float, guiHeight: Float): Pair<Float, Float> = when (anchor) {
    HudCode.ANCHOR_PARTY -> PARTY_ORIGIN to PARTY_ORIGIN
    // The objectives anchor, the only other a panel is on: the right edge, from the middle row of the screen's laid
    // out height
    else -> guiWidth - OBJECTIVES_MARGIN to floor(ceil(guiHeight) / 2f) - OBJECTIVES_OFFSET
  }

  // Where DR's shader draws the book it shows the tab menu as, from the tab list's header: across, from [left] to
  // [right], where the tab list draws the header's glyphs, as the shader leaves them there; and down, the [lines] they
  // take from the book's top, which the shader moves each of them to
  fun book(left: Float, right: Float, lines: IntRange) =
    PanelRect(left, BOOK_TOP + lines.first, right, BOOK_TOP + lines.last + 1f)

  // The cards down the right of the screen, each on a background DR draws of swatches, stacked with gaps between them.
  // A card with the hot zone's or elite progress's icon in it is split into its sections, and the rest are objectives.
  private fun cards(runs: List<HudRun>, glyphs: HudGlyphs, reaches: List<Pair<Float, Float>?>): List<PanelPiece> {
    val side = runs.indices.filter { runs[it].code?.anchor == HudCode.ANCHOR_OBJECTIVES }
    if (side.isEmpty()) return emptyList()

    val backgrounds = merge(side.filter { runs[it].code?.swatch != null }.map { linesOf(runs[it]) })
    val objectives = ArrayList<Int>()
    val pieces = ArrayList<PanelPiece>()
    for ((card, inCard) in side.groupBy { cardOf(backgrounds, lineOf(runs[it])) }) {
      val cardLines = backgrounds.getOrNull(card) ?: inCard.map { linesOf(runs[it]) }.reduce(::span)
      val sections = sections(cardLines, inCard, runs, glyphs)
      if (sections.isEmpty()) {
        objectives += inCard
        continue
      }
      for ((panel, band) in sections) {
        val inSection = inCard.filter { linesOf(runs[it]).overlaps(band) }
        piece(panel, HudCode.ANCHOR_OBJECTIVES, inSection, band, runs, reaches)?.let(pieces::add)
      }
    }
    val objectivesPiece = piece(HudPanel.OBJECTIVES, HudCode.ANCHOR_OBJECTIVES, objectives, null, runs, reaches)
    return listOfNotNull(objectivesPiece) + pieces
  }

  // The sections of a card that each start at a hot zone or elite progress icon, and the rows each takes. The first
  // starts at the card's top, and each after it at the top of the strip its heading is drawn on.
  private fun sections(
    card: IntRange,
    inCard: List<Int>,
    runs: List<HudRun>,
    glyphs: HudGlyphs,
  ): List<Pair<HudPanel, IntRange>> {
    val headings = inCard.mapNotNull { index ->
      val run = runs[index]
      if (run.code?.kind != HudCode.KIND_TEXT) return@mapNotNull null
      val codePoints = run.text.codePoints().toArray()
      val panel = when {
        codePoints.any { it in glyphs.hotZoneIcon } -> HudPanel.HOT_ZONE
        codePoints.any { it in glyphs.eliteIcon } -> HudPanel.ELITE
        else -> return@mapNotNull null
      }
      lineOf(run) to panel
    }.distinctBy { it.first }.sortedBy { it.first }
    if (headings.isEmpty()) return emptyList()

    val strips = inCard.filter { runs[it].code?.swatch != null }.map { linesOf(runs[it]) }
    val tops = ArrayList<Int>()
    for ((line, _) in headings) {
      val previous = tops.lastOrNull()
      val stripTop = strips.filter { line in it }.maxOfOrNull { it.first } ?: line
      tops += if (previous == null) card.first else max(stripTop, previous + 1)
    }
    return headings.mapIndexedNotNull { index, (_, panel) ->
      val bottom = tops.getOrNull(index + 1)?.minus(1) ?: card.last
      if (tops[index] > bottom) null else panel to tops[index]..bottom
    }
  }

  private fun piece(
    panel: HudPanel,
    anchor: Int,
    indices: List<Int>,
    clip: IntRange?,
    runs: List<HudRun>,
    reaches: List<Pair<Float, Float>?>,
  ): PanelPiece? {
    val drawn = indices.filter { reaches[it] != null }
    if (drawn.isEmpty()) return null
    var lines = drawn.map { linesOf(runs[it]) }.reduce(::span)
    if (clip != null) lines = max(lines.first, clip.first)..min(lines.last, clip.last)
    val left = drawn.minOf { reaches[it]!!.first }
    val right = drawn.maxOf { reaches[it]!!.second }
    return PanelPiece(panel, anchor, indices.toSet(), lines, left, right, clip != null)
  }

  // The pen positions either side of what each run draws, from the title's start, or null for a run of only spaces
  private fun reaches(runs: List<HudRun>, glyphs: HudGlyphs, advance: (Int, Int) -> Float): List<Pair<Float, Float>?> {
    var pen = 0f
    return runs.mapIndexed { index, run ->
      var left = Float.POSITIVE_INFINITY
      var right = Float.NEGATIVE_INFINITY
      for (codePoint in run.text.codePoints().toArray()) {
        val width = advance(index, codePoint)
        if (!glyphs.isSpace(codePoint)) {
          left = min(left, pen)
          right = max(right, pen + width)
        }
        pen += width
      }
      if (left <= right) left to right else null
    }
  }

  // The card a line is on: the background it's in, or failing that the last one starting above it
  private fun cardOf(backgrounds: List<IntRange>, line: Int): Int {
    val inside = backgrounds.indexOfFirst { line in it }
    if (inside >= 0) return inside
    return backgrounds.indexOfLast { it.first <= line }.takeIf { it >= 0 } ?: if (backgrounds.isEmpty()) -1 else 0
  }

  // Spans that overlap or meet joined into one
  private fun merge(spans: List<IntRange>): List<IntRange> {
    val merged = ArrayList<IntRange>()
    for (lines in spans.sortedBy { it.first }) {
      val last = merged.lastOrNull()
      if (last != null && lines.first <= last.last + 1) {
        merged[merged.lastIndex] = span(last, lines)
      } else {
        merged += lines
      }
    }
    return merged
  }

  private fun span(a: IntRange, b: IntRange) = min(a.first, b.first)..max(a.last, b.last)

  private fun IntRange.overlaps(other: IntRange) = first <= other.last && last >= other.first

  private fun lineOf(run: HudRun) = run.code?.line ?: 0

  private fun linesOf(run: HudRun): IntRange {
    val code = run.code ?: return 0..0
    return code.line until code.line + code.height
  }
}
