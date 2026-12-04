package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.resources.Identifier

// The mod's bars and meters are capsules, drawn by a shader that works out each one's edge and outline per pixel, so
// they're smooth at any size
object Capsules {
  val SHADER: Identifier = Identifier.fromNamespaceAndPath("dr_improvement_mod", "core/nametag_bar")

  // DR's meter track
  private const val TRACK_COLOUR = 0x2A2A2A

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
}
