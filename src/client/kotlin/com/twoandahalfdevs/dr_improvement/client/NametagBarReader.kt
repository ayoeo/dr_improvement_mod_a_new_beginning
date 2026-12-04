package com.twoandahalfdevs.dr_improvement.client

import kotlin.math.max
import kotlin.math.min

// What DR's health bar under a nametag shows. Health, guard and overhealth are counted in pipes out of [pipes].
class NametagBarReading<S>(
  // The number on the bar, null if it has none
  val hp: Int?,
  // Null when the guard covers all of the health, which leaves how much is under it unknown
  val health: Int?,
  val guard: Int,
  val overhealth: Int,
  val pipes: Int,
  // Each element's share of the buildup meter by colour, in the order DR draws them. Empty while nothing's built up.
  val buildup: List<Pair<Int, Float>>,
  // The effect icons either side of the bar in DR's order, without the spacing it lays them out with: buffs on the left
  // and debuffs on the right
  val left: List<Pair<S, Int>>,
  val right: List<Pair<S, Int>>,
)

// DR's elemental debuffs, by the icon it shows for each right of the bar
enum class Element(val icon: Int) {
  VOID(0xF305),
  FIRE(0xF300),
  ICE(0xF301),
  PURE(0xF304),
  POISON(0xF303),
  SHOCK(0xF302);

  companion object {
    fun of(icon: Int): Element? = entries.firstOrNull { it.icon == icon }

    // The side each element goes on wherever the mod lays them out either side of a middle, on nametags and by the
    // crosshair. Each side's elements, outermost first.
    val LEFT_SIDE = listOf(ICE, PURE, SHOCK)
    val RIGHT_SIDE = listOf(VOID, POISON, FIRE)
  }
}

// Shares of max hp
data class NametagBarFill(val health: Float, val guard: Float, val overhealth: Float)

// Where health, guard and overhealth end along the bar, 0 to 1, in that order from the left
data class NametagBarStops(val health: Float, val guard: Float, val overhealth: Float)

// DR draws the bar as a line of text in its pack's default font: a row of pipes with the hp number in the middle, and
// a line along their bottom for the elemental buildup that procs a debuff when it fills. Each pipe's colour says what
// fills it. The guard is drawn over the start of the health, overhealth follows the health in a darker shade of its
// colour, and dark gray is empty.
object NametagBarReader {
  private const val PIPE = 0xF020

  // 1 to 3 pixels of line each: buildup in its element's colour, then the empty rest of the meter
  private val BUILDUP = 0xF021..0xF023
  private val TRACK = 0xF024..0xF026

  // The pack's spaces, which DR lays the line out with: back 1 to 128 pixels, back 3.5, and zero width
  private val SPACES = ((0xF000..0xF007) + 0xF014 + (0xF040..0xF04F)).toSet()

  private const val GUARD_COLOUR = 0xAAAAB2
  private const val EMPTY_COLOUR = 0x555555
  private const val WHITE = 0xFFFFFF

  // One line of a nametag as each code point with its style. Null if the line isn't a bar.
  fun <S> read(glyphs: List<Pair<S, Int>>, colour: (S) -> Int?): NametagBarReading<S>? {
    val first = glyphs.indexOfFirst { isBar(it.second) }
    if (first < 0) return null
    val last = glyphs.indexOfLast { isBar(it.second) }
    val bar = glyphs.subList(first, last + 1)

    val digits = bar.filter { it.second in '0'.code..'9'.code }
    // DR colours the number like the health
    val healthColour = digits.firstOrNull()?.let { colour(it.first) }
      ?: bar.firstOrNull { it.second == PIPE && colour(it.first) != GUARD_COLOUR && colour(it.first) != EMPTY_COLOUR }
        ?.let { colour(it.first) }

    var pipes = 0
    var guard = 0
    var health = 0
    var overhealth = 0
    for ((style, codePoint) in bar) {
      if (codePoint != PIPE) continue
      pipes++
      when (colour(style)) {
        GUARD_COLOUR -> guard++
        EMPTY_COLOUR -> {}
        healthColour -> health++
        else -> overhealth++
      }
    }
    if (pipes == 0) return null

    return NametagBarReading(
      hp = digits.joinToString("") { Character.toString(it.second) }.toIntOrNull(),
      health = if (health > 0 || guard == 0) guard + health else null,
      guard = guard,
      overhealth = overhealth,
      pipes = pipes,
      buildup = buildup(bar, colour),
      left = withoutSpacing(glyphs.subList(0, first)),
      right = withoutSpacing(glyphs.subList(last + 1, glyphs.size)),
    )
  }

  // The elemental debuffs among the icons right of the bar
  fun <S> elements(icons: List<Pair<S, Int>>): Set<Element> = icons.mapNotNull { Element.of(it.second) }.toSet()

  // DR fills round(pipes * hp / max hp) pipes with health, so a reading that shows the health gives max hp. One pipe
  // is too rough, as DR keeps one filled for anything alive.
  fun maxHealth(reading: NametagBarReading<*>): Float? {
    val health = reading.health ?: return null
    val hp = reading.hp ?: return null
    if (health < 2) return null
    return hp.toFloat() * reading.pipes / health
  }

  // [maxHealth] is from an earlier reading, for when the guard hides the health under it
  fun fill(reading: NametagBarReading<*>, maxHealth: Float?): NametagBarFill {
    val pipes = reading.pipes.toFloat()
    val guard = reading.guard / pipes
    val health = when {
      reading.health != null -> reading.health / pipes
      reading.hp != null && maxHealth != null && maxHealth > 0f -> min(reading.hp / maxHealth, guard)
      // All the bar says is that it's no more than the guard
      else -> guard
    }
    return NametagBarFill(health, guard, reading.overhealth / pipes)
  }

  // Past max hp, the whole bar shrinks to fit, so the guard and overhealth still show at full health
  fun stops(fill: NametagBarFill): NametagBarStops {
    val scale = 1f / max(1f, fill.health + fill.guard + fill.overhealth)
    val health = fill.health * scale
    val guard = health + fill.guard * scale
    return NametagBarStops(health, guard, guard + fill.overhealth * scale)
  }

  private fun <S> buildup(bar: List<Pair<S, Int>>, colour: (S) -> Int?): List<Pair<Int, Float>> {
    // Neighbouring pieces of one colour are one element's
    val built = ArrayList<Pair<Int, Int>>()
    var track = 0
    for ((style, codePoint) in bar) {
      when (codePoint) {
        in BUILDUP -> {
          val pixels = codePoint - BUILDUP.first + 1
          val elementColour = colour(style) ?: WHITE
          val previous = built.lastOrNull()
          if (previous?.first == elementColour) {
            built[built.lastIndex] = elementColour to previous.second + pixels
          } else {
            built += elementColour to pixels
          }
        }

        in TRACK -> track += codePoint - TRACK.first + 1
      }
    }

    if (built.isEmpty()) return emptyList()
    val total = built.sumOf { it.second } + track
    return built.map { (elementColour, pixels) -> elementColour to pixels.toFloat() / total }
  }

  private fun isBar(codePoint: Int) = codePoint == PIPE || codePoint in BUILDUP || codePoint in TRACK

  private fun isSpacing(codePoint: Int) = codePoint == ' '.code || codePoint in SPACES

  private fun <S> withoutSpacing(glyphs: List<Pair<S, Int>>): List<Pair<S, Int>> = glyphs.filter { !isSpacing(it.second) }
}
