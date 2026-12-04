package com.twoandahalfdevs.dr_improvement.client

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

// The cooldowns DR shortens by the player's cooldown recovery, at their length with none. [nodeMillis] are what a
// skill node could take off that one alone, and [effectsAtStart] is whether the buffs shown as potion effects count
// toward it as it starts.
enum class CooldownKind(
  val baseMillis: Double,
  val title: String? = null,
  val nodeMillis: DoubleArray = doubleArrayOf(0.0),
  val effectsAtStart: Boolean = true,
) {
  DASH(7_000.0),

  // It sheds a chill before it starts, and hastes after, so only a fish counts toward its own cooldown
  THE_FAST(45_000.0, "The Fast", effectsAtStart = false),
  DEATHS_GRASP(50_000.0, "Death's Grasp"),
  BERSERK(55_000.0, "Berserk"),

  // Sanctity adds 2 to 10% to the cdr for it alone, but in whole seconds of its base length: 6s off at 10%, but 2s at
  // 4%, at any cdr. Which way DR rounds isn't known, so any whole second up to 6 is tried. DR leaves it out of the
  // length it draws the shade against, so with it, the shade starts short of full.
  DIVINE_PROTECTION(60_000.0, "Divine Protection", DoubleArray(7) { it * 1_000.0 }),
  ;

  // DR caps the cdr
  fun lengthMillis(percent: Int): Double = baseMillis * (1 - min(percent, MAX_RECOVERY) / 100.0)

  companion object {
    const val MAX_RECOVERY = 90

    // The class ability DR names as it's cast
    fun ability(title: String): CooldownKind? = entries.firstOrNull { it.title == title }
  }
}

// A cooldown DR shortens by the player's cooldown recovery (cdr): a whole percent, summed from gear, skills and buffs.
// Its length is fixed as it starts, at its base length less the cdr then and any node, but DR draws its shade against
// the length one starting now would have, leaving out the node: min(16, ceil(16 × time left / that length)). So when
// the cdr changes partway, the shade jumps and falls at a new pace, while the end stays where it was.
//
// DR shows the slot empty between cooldowns, except when one starts in the tick the last one ends, as a dash or cast
// sent just early over a slow connection does. Then the shade only rises, so the dash or cast is what tells it apart
// from the cdr changing.
//
// DR doesn't show the cdr from gear and skills, so every whole percent is tried against the shade, with the buffs' cdr
// at the time (see BuffRecovery). Those that can't explain the shade drop out, and of the rest, the one nearest what
// earlier cooldowns showed is taken.
class ScaledCooldown(kind: CooldownKind? = null) {
  var kind: CooldownKind? = kind
    set(value) {
      // The node is the kind's
      if (value != field) nodeMillis = null
      field = value
    }

  var shade: Int? = null
    private set

  // Whether the slot's been seen since joining, so that a shade appearing is a cooldown starting rather than one that
  // was already running
  var seen = false
    private set

  // What the cooldown could be, from when it started
  private var fits: Fits? = null

  // For a cooldown that was already running when first seen: its end, from the last row to fall
  private var anchoredEnd: Double? = null

  // What the node took off the last cooldown, kept like the cdr it went with. Null until one has shown it, or since
  // the skills were reset.
  private var nodeMillis: Double? = null

  // When the cooldown on show started: the title its shade appeared on, or rose on as it started
  private var startedAt: Double? = null

  // When the dash or cast that starts a cooldown came, until a shade starts from it
  private var triggeredAt: Double? = null

  // The last title the shade rose on without starting a cooldown, in case the dash or cast comes just after it
  private var rose: Rise? = null

  private class Rise(val at: Double, val shade: Int, val buffs: BuffPercents)

  // A title held until the shade changes, in case it's the last before the change, which places the change as closely
  // as the first title after it
  private var held: Observation? = null

  private data class Observation(val at: Double, val shade: Int?, val percent: Int)

  // Returns the cdr from gear and skills that a cooldown ending with this title showed, if it fit well enough to tell
  fun update(shade: Int?, now: Double, buffs: BuffPercents, learned: Int?): Int? {
    val previous = this.shade
    this.shade = shade
    val kind = kind
    if (shade != null && previous != null && shade > previous) {
      if (within(triggeredAt, now)) start(now, buffs) else rose = Rise(now, shade, buffs)
    } else if (shade != null && previous == null) {
      start(now, buffs)
    }
    seen = true

    val fits = fits
    if (fits == null) {
      anchoredEnd = when {
        shade == null -> null
        kind != null && learned != null && previous != null && shade == previous - 1 && buffs.settled ->
          now + shade * kind.lengthMillis(learned + buffs.percent) / FULL
        else -> anchoredEnd
      }
      return null
    }

    if (shade != previous) {
      held?.let { fits.score(it.at, it.shade, it.percent) }
      held = null
      if (buffs.settled) fits.score(now, shade, buffs.percent)
    } else if (buffs.settled) {
      held = Observation(now, shade, buffs.percent)
    }
    if (shade != null) return null

    this.fits = null
    val best = fits.best(learned, nodeMillis)?.takeIf { fits.misses[it] <= LEARNING_MISSES } ?: return null
    nodeMillis = fits.node(best)
    return fits.recovery(best)
  }

  // Null with no shade, or while it's too unsure to say
  fun remainingMillis(now: Double, learned: Int?): Double? {
    if (shade == null) return null
    val fits = fits
    val end = if (fits != null) fits.best(learned, nodeMillis)?.let(fits::end) else anchoredEnd
    return end?.let { (it - now).coerceAtLeast(0.0) }
  }

  // The dash or cast that starts this cooldown came. It's in the same tick as the title the shade fills on, before or
  // after it, or the tick before.
  fun onTriggered(now: Double) {
    val rose = rose
    when {
      // The one on show
      within(startedAt, now) -> {}
      rose != null && within(rose.at, now) -> {
        start(rose.at, rose.buffs)
        if (rose.buffs.settled) fits?.score(rose.at, rose.shade, rose.buffs.percent)
      }
      else -> triggeredAt = now
    }
  }

  // The node may have changed, so it's unknown until a cooldown shows it again
  fun onSkillsReset() {
    nodeMillis = null
  }

  // Forgets the cooldown but keeps its kind and node, which belong to the character rather than the connection
  fun reset() {
    shade = null
    seen = false
    fits = null
    anchoredEnd = null
    startedAt = null
    triggeredAt = null
    rose = null
    held = null
  }

  // A cooldown starts with the title at [at]. One already running when the slot's first seen isn't timed from it.
  private fun start(at: Double, buffs: BuffPercents) {
    val kind = kind
    fits = if (seen && kind != null) {
      val starting = if (kind.effectsAtStart) buffs.starting else buffs.fishStarting
      Fits(kind, at, starting.toIntArray())
    } else {
      null
    }
    startedAt = at
    triggeredAt = null
    rose = null
    anchoredEnd = null
    held = null
  }

  private fun within(at: Double?, now: Double) = at != null && now - at <= TRIGGER_WINDOW_MILLIS

  // Every combination of what the cooldown could be: the cdr from gear and skills, the buffs' as it started (see
  // BuffPercents.starting), what the node takes off, and how far into its first tick it had run as DR drew the shade
  // appearing. DR times cooldowns in milliseconds, so that last part moves which tick each row lands on.
  private class Fits(private val kind: CooldownKind, private val start: Double, private val starting: IntArray) {
    private val nodes = kind.nodeMillis
    private val size = (CooldownKind.MAX_RECOVERY + 1) * starting.size * nodes.size * PHASES.size

    // The titles each can't explain, even allowing a tick either way, as packets can arrive a tick late
    val misses = IntArray(size)

    // Those each doesn't explain to the tick
    private val inexact = IntArray(size)

    // Those far behind the best aren't scored any more
    private val live = BooleanArray(size) { true }

    fun recovery(i: Int) = i / (starting.size * nodes.size * PHASES.size)

    fun node(i: Int) = nodes[i / PHASES.size % nodes.size]

    private fun startingIndex(i: Int) = i / (nodes.size * PHASES.size) % starting.size

    private fun startingPercent(i: Int) = starting[startingIndex(i)]

    private fun phase(i: Int) = PHASES[i % PHASES.size]

    fun score(at: Double, shade: Int?, buffPercent: Int) {
      var least = Int.MAX_VALUE
      for (i in 0 until size) {
        if (!live[i]) continue
        val length = lengthMillis(i)
        val drawnLength = kind.lengthMillis(recovery(i) + buffPercent)
        val elapsed = at - start + phase(i) * TICK_MILLIS
        if (shadeAt(length, drawnLength, elapsed) != shade) {
          inexact[i]++
          val nearly = shadeAt(length, drawnLength, elapsed - TICK_MILLIS) == shade ||
            shadeAt(length, drawnLength, elapsed + TICK_MILLIS) == shade
          if (!nearly) misses[i]++
        }
        least = min(least, misses[i])
      }
      for (i in 0 until size) live[i] = live[i] && misses[i] <= least + PRUNED_MISSES
    }

    // The tick DR clears the slot on
    fun end(i: Int): Double = start + ceil(lengthMillis(i) / TICK_MILLIS - phase(i) - EPSILON) * TICK_MILLIS

    private fun lengthMillis(i: Int) = kind.lengthMillis(recovery(i) + startingPercent(i)) - node(i)

    // Of those that explain the most titles, the one nearest what's been learned. Before the cdr's been learned, the
    // middle one, once they all end within a few percent of the base length of each other. Before the node has, none
    // while the shade could still be more than one node's.
    fun best(learned: Int?, learnedNode: Double?): Int? {
      val fitting = ArrayList<Int>()
      var fewest = Int.MAX_VALUE
      var fewestInexact = Int.MAX_VALUE
      for (i in 0 until size) {
        if (!live[i]) continue
        if (misses[i] < fewest || (misses[i] == fewest && inexact[i] < fewestInexact)) {
          fewest = misses[i]
          fewestInexact = inexact[i]
          fitting.clear()
        }
        if (misses[i] == fewest && inexact[i] == fewestInexact) fitting += i
      }
      if (fitting.isEmpty()) return null
      if (learned == null) {
        val ends = fitting.map(::end)
        if (ends.max() - ends.min() > UNSURE_SHARE * kind.baseMillis) return null
        return fitting.sortedBy(::recovery)[fitting.size / 2]
      }
      val best = fitting.minWith(
        compareBy(
          { abs(recovery(it) - learned) },
          { startingIndex(it) },
          { abs(node(it) - (learnedNode ?: 0.0)) },
          { phase(it) },
        ),
      )
      val nodeUnsure = learnedNode == null && fitting.any { recovery(it) == recovery(best) && node(it) != node(best) }
      return best.takeUnless { nodeUnsure }
    }

    // The shade DR draws [elapsed] into a cooldown [length] long, against [drawnLength]
    private fun shadeAt(length: Double, drawnLength: Double, elapsed: Double): Int? {
      val left = length - elapsed
      if (left <= EPSILON) return null
      return ceil(FULL * left / drawnLength - EPSILON).toInt().coerceIn(1, FULL)
    }
  }

  companion object {
    private const val FULL = ShadeTimer.FULL
    private const val TICK_MILLIS = GameClock.MILLIS_PER_TICK.toDouble()

    // How far into its first tick a cooldown had run as DR drew it full, in ticks. It was under one across the recorded
    // sessions.
    private val PHASES = doubleArrayOf(0.0, 0.25, 0.5, 0.75)

    // How far apart a dash or cast and the title its shade fills on can arrive. They were at most a tick apart across
    // the recorded sessions, which a jittery connection can spread.
    private const val TRIGGER_WINDOW_MILLIS = 5 * TICK_MILLIS

    private const val PRUNED_MISSES = 3
    private const val LEARNING_MISSES = 2
    private const val UNSURE_SHARE = 0.05
    private const val EPSILON = 1e-6
  }
}

// A cooldown DR shows only as a shade over its icon, falling a row at a time from the full 16 rows to gone, at a fixed
// [stepMillis] a row. DR doesn't send the time left, so it's timed from when the shade last filled or fell a row.
class ShadeTimer(private val stepMillis: Double) {
  var shade: Int? = null
    private set

  // A moment when exactly that many rows' worth of time was left: when the shade filled, or last fell a single row
  private var anchor: Anchor? = null

  private data class Anchor(val at: Double, val rows: Int)

  fun update(shade: Int?, now: Double) {
    val previous = this.shade
    if (shade == previous) return

    anchor = when {
      shade == null -> null
      shade == FULL -> Anchor(now, FULL)
      previous != null && shade == previous - 1 -> Anchor(now, shade)
      // Any other jump leaves the time within the row unknown, unless the time from the anchor is still on it
      else -> anchor?.takeIf { previous != null && shade < previous && fits(it, shade, now) }
    }
    this.shade = shade
  }

  // Null with no shade
  fun remainingMillis(now: Double): Double? {
    val shade = shade ?: return null
    val left = anchor?.let { it.rows * stepMillis - (now - it.at) } ?: ((shade - 0.5) * stepMillis)
    return left.coerceIn((shade - 1) * stepMillis, shade * stepMillis)
  }

  fun reset() {
    shade = null
    anchor = null
  }

  // Whether the time left by [anchor] is on [shade]'s row
  private fun fits(anchor: Anchor, shade: Int, now: Double): Boolean {
    val left = anchor.rows * stepMillis - (now - anchor.at)
    return left > (shade - 1) * stepMillis - SLACK_MILLIS && left <= shade * stepMillis + SLACK_MILLIS
  }

  companion object {
    const val FULL = 16

    // Titles arrive a tick or two either side of when DR's cooldown reaches a row
    private const val SLACK_MILLIS = 100.0
  }
}

// The cooldowns on the slots beside the hotbar, kept from title to title
class HotbarCooldowns {
  // Ability slots by their icon's head
  private val abilities = HashMap<String, ScaledCooldown>()

  // Which ability each head is, from the cast that started it cooling. The icons are DR's, so it outlasts the
  // connection.
  private val abilityKinds = HashMap<String, CooldownKind>()

  // Heads whose cooldown started with no class ability cast, like an artifact's. DR only announces the class ability's
  // casts. Kept like the kinds.
  private val otherHeads = HashSet<String>()

  // When each slot's cooldown started with no cast yet, in case the cast's chat line comes just after
  private val uncastStarts = HashMap<String, Double>()

  private val potion = ShadeTimer(POTION_STEP_MILLIS)
  private val dash = ScaledCooldown(CooldownKind.DASH)

  // The cdr from gear and skills, as the last cooldown to end showed it. It belongs to the character rather than the
  // connection, so it's kept.
  var recoveryPercent: Int? = null
    private set

  // The class ability's slot, found as the one that starts cooling as it's cast
  private var abilityHead: String? = null
  private var castAt: Double? = null
  private var castKind: CooldownKind? = null

  private var spinning = false

  // Whether DR's slots have been seen since joining
  var seen = false
    private set

  // Null until DR's slots have been seen
  var potions: Int? = null
    private set

  fun onCast(now: Double, kind: CooldownKind?) {
    // DR sends the chat line first, but one that comes just after the title its slot started cooling on still shows
    // which slot it is
    val started = uncastStarts.entries.firstOrNull { now - it.value <= CAST_WINDOW_MILLIS }?.key
    if (started != null) {
      uncastStarts.remove(started)
      identify(started, kind)
    } else {
      castAt = now
      castKind = kind
    }
    classAbility()?.onTriggered(now)
  }

  // DR spins the player as with a riptide trident for a few ticks from each dash, and for nothing else
  fun onSpin(now: Double, spinning: Boolean) {
    if (spinning && !this.spinning) dash.onTriggered(now)
    this.spinning = spinning
  }

  fun onChat(message: String) {
    if (message.trim() == SKILLS_RESET) abilities.values.forEach(ScaledCooldown::onSkillsReset)
  }

  fun update(slots: List<HotbarSlot>, now: Double, buffs: BuffPercents = BuffPercents()) {
    seen = true
    val justCast = castAt?.let { now - it <= CAST_WINDOW_MILLIS } == true
    val shown = HashSet<String>()
    for (slot in slots) {
      val head = slot.head
      if (slot.kind != SlotKind.ABILITY || head == null) continue
      shown += head
      val timer = abilities.getOrPut(head) { ScaledCooldown(abilityKinds[head]) }
      // Shown by a cast on an earlier connection
      if (abilityHead == null && head in abilityKinds) abilityHead = head
      if (timer.shade == null && slot.shade != null) {
        when {
          justCast -> {
            identify(head, castKind)
            castAt = null
          }
          // One already cooling when first seen could be either
          timer.seen -> uncastStarts[head] = now
        }
      }
      learn(timer.update(slot.shade, now, buffs, recoveryPercent))
    }
    for ((head, timer) in abilities) {
      if (head !in shown) learn(timer.update(null, now, buffs, recoveryPercent))
    }
    val uncast = uncastStarts.filterValues { now - it > CAST_WINDOW_MILLIS }.keys
    otherHeads += uncast
    uncastStarts.keys -= uncast

    val potionSlot = slots.firstOrNull { it.kind == SlotKind.POTION }
    potion.update(potionSlot?.shade, now)
    // DR leaves the potion slot out while every charge is there
    potions = when {
      potionSlot == null -> MAX_POTIONS
      potionSlot.count in 0..MAX_POTIONS -> potionSlot.count
      else -> potions
    }

    // DR adds the dash slot only while the dash cools down
    learn(dash.update(slots.firstOrNull { it.kind == SlotKind.DASH }?.shade, now, buffs, recoveryPercent))
  }

  // The class ability's cooldown, null when it's ready
  fun ability(now: Double): Cooldown? {
    val timer = classAbility() ?: return null
    if (timer.shade == null) return null
    return Cooldown(timer.remainingMillis(now, recoveryPercent))
  }

  // The time until the next potion charge, null while every charge is there
  fun potionRechargeMillis(now: Double): Double? = potion.remainingMillis(now)

  // The dash's cooldown, null when it's ready
  fun dash(now: Double): Cooldown? =
    if (dash.shade == null) null else Cooldown(dash.remainingMillis(now, recoveryPercent))

  fun reset() {
    abilities.values.forEach(ScaledCooldown::reset)
    potion.reset()
    dash.reset()
    abilityHead = null
    uncastStarts.clear()
    castAt = null
    castKind = null
    spinning = false
    seen = false
    potions = null
  }

  // The class ability's slot once a cast has shown which it is. Before then, any ability cooling that isn't known to be
  // another, as one already cooling on joining could be either.
  private fun classAbility(): ScaledCooldown? =
    abilityHead?.let(abilities::get) ?: abilities.entries.firstOrNull { (head, timer) ->
      timer.shade != null && head !in otherHeads && head !in uncastStarts
    }?.value

  private fun identify(head: String, kind: CooldownKind?) {
    abilityHead = head
    otherHeads -= head
    kind?.let {
      abilityKinds[head] = it
      abilities[head]?.kind = it
    }
  }

  private fun learn(percent: Int?) {
    if (percent != null) recoveryPercent = percent
  }

  // The time left is null until it's known
  data class Cooldown(val remainingMillis: Double?)

  companion object {
    // DR's potion charges, shared by drinkable and splash potions
    const val MAX_POTIONS = 5

    // A potion charge comes back after exactly a minute
    private const val POTION_STEP_MILLIS = 60_000.0 / ShadeTimer.FULL

    // The ability's slot starts cooling in the same tick as the cast's chat line, or the next, with room for a slow
    // connection either way
    private const val CAST_WINDOW_MILLIS = 1_000.0

    private const val SKILLS_RESET = "Your skill points have been reset!"
  }
}
