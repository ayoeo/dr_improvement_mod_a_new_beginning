package com.twoandahalfdevs.dr_improvement.client

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// Which side of a panel, and of the screen, a placement measures from: left, centre or right across, and top, middle
// or bottom down
enum class PanelEdge { START, CENTER, END }

// Where the player put a panel: how far its edge is from the same edge of the screen. Measuring from the nearest edges
// keeps a panel in its corner on any size of screen, and as DR grows or shrinks it. The distances can be fractions of
// a pixel: DR draws the cards from the screen's right edge, which can fall between pixels, so a card moved by whole
// pixels can be a fraction from the left edge.
data class PanelPlacement(
  var horizontal: PanelEdge = PanelEdge.START,
  var vertical: PanelEdge = PanelEdge.START,
  var x: Float = 0f,
  var y: Float = 0f,
)

// Where the player put a panel, or null where DR draws it, and whether it only shows with the tab menu open
data class PanelSettings(var placement: PanelPlacement? = null, var tabMenu: Boolean = false) {
  val isDefault: Boolean get() = placement == null && !tabMenu
}

// A line a dragged panel lined up with, [at] across the screen or down it, and which side of the panel is on it
data class SnapLine(val at: Float, val side: PanelEdge)

// A dragged panel moved onto the lines it lines up with across and down, each null where it lines up with none
data class Snap(val rect: PanelRect, val x: SnapLine?, val y: SnapLine?)

// The lines dragged panels line up with: down the screen at each of [xs], and across it at each of [ys]
class SnapTargets(val xs: List<Float>, val ys: List<Float>)

object PanelLayout {
  // How near, in gui pixels, a dragged panel's side or middle comes to a line before it lines up with it
  const val SNAP_REACH = 4f

  // How far to move a panel DR draws at [rect] to its placement, in whole gui pixels, keeping it on the screen
  fun shift(rect: PanelRect, placement: PanelPlacement?, screenWidth: Float, screenHeight: Float): Pair<Int, Int> {
    if (placement == null) return 0 to 0
    val dx = point(placement.horizontal, 0f, screenWidth) + placement.x -
      point(placement.horizontal, rect.left, rect.right)
    val dy = point(placement.vertical, 0f, screenHeight) + placement.y -
      point(placement.vertical, rect.top, rect.bottom)
    return kept(rect, dx, dy, screenWidth, screenHeight)
  }

  // The placement that moves a panel DR draws at [rect] [dx] and [dy] from there, to the nearest whole pixels that keep
  // it on the screen
  fun placementFor(rect: PanelRect, dx: Float, dy: Float, screenWidth: Float, screenHeight: Float): PanelPlacement {
    val (x, y) = kept(rect, dx, dy, screenWidth, screenHeight)
    return placementAt(rect.moved(x.toFloat(), y.toFloat()), screenWidth, screenHeight)
  }

  // The placement that keeps a panel at [rect], measured from the edges of whichever third of the screen its middle is
  // in
  fun placementAt(rect: PanelRect, screenWidth: Float, screenHeight: Float): PanelPlacement {
    val horizontal = nearestEdge((rect.left + rect.right) / 2f, screenWidth)
    val vertical = nearestEdge((rect.top + rect.bottom) / 2f, screenHeight)
    val x = point(horizontal, rect.left, rect.right) - point(horizontal, 0f, screenWidth)
    val y = point(vertical, rect.top, rect.bottom) - point(vertical, 0f, screenHeight)
    return PanelPlacement(horizontal, vertical, x, y)
  }

  // The screen's edges and middle, and the sides and middle of each of [others]
  fun snapTargets(others: List<PanelRect>, screenWidth: Float, screenHeight: Float): SnapTargets {
    val rects = listOf(PanelRect(0f, 0f, screenWidth, screenHeight)) + others
    return SnapTargets(
      rects.flatMap { rect -> PanelEdge.entries.map { point(it, rect.left, rect.right) } },
      rects.flatMap { rect -> PanelEdge.entries.map { point(it, rect.top, rect.bottom) } },
    )
  }

  // [rect] moved, across and down, onto the nearest line one of its sides or its middle is within reach of
  fun snap(rect: PanelRect, targets: SnapTargets): Snap {
    val x = nearestLine(rect.left, rect.right, targets.xs)
    val y = nearestLine(rect.top, rect.bottom, targets.ys)
    val dx = x?.let { it.at - point(it.side, rect.left, rect.right) } ?: 0f
    val dy = y?.let { it.at - point(it.side, rect.top, rect.bottom) } ?: 0f
    return Snap(rect.moved(dx, dy), x, y)
  }

  private fun nearestLine(start: Float, end: Float, lines: List<Float>): SnapLine? {
    fun distance(line: SnapLine) = abs(line.at - point(line.side, start, end))
    return PanelEdge.entries.flatMap { side -> lines.map { SnapLine(it, side) } }
      .minByOrNull(::distance)
      ?.takeIf { distance(it) <= SNAP_REACH }
  }

  // [dx] and [dy] to whole pixels, kept to moves that leave all of a panel at [rect] on the screen, or as much as fits
  // from the top left
  private fun kept(rect: PanelRect, dx: Float, dy: Float, screenWidth: Float, screenHeight: Float): Pair<Int, Int> =
    keptOnAxis(rect.left, rect.right, dx, screenWidth) to keptOnAxis(rect.top, rect.bottom, dy, screenHeight)

  private fun keptOnAxis(start: Float, end: Float, shift: Float, screen: Float): Int =
    shift.roundToInt().coerceAtMost(floor(screen - end).toInt()).coerceAtLeast(ceil(-start).toInt())

  private fun nearestEdge(middle: Float, screen: Float) = when {
    middle < screen / 3f -> PanelEdge.START
    middle > screen * 2f / 3f -> PanelEdge.END
    else -> PanelEdge.CENTER
  }

  private fun point(edge: PanelEdge, start: Float, end: Float) = when (edge) {
    PanelEdge.START -> start
    PanelEdge.CENTER -> (start + end) / 2f
    PanelEdge.END -> end
  }
}
