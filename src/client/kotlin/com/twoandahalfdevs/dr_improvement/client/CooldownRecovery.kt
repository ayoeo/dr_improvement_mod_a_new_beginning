package com.twoandahalfdevs.dr_improvement.client

import kotlin.math.abs

// The buffs' cooldown recovery (cdr) as a title arrives: what it adds up to, whether DR's HUD can be trusted to show
// it yet, and what a cooldown starting now could have been given, likeliest first, from all the buffs or from the
// fish alone
data class BuffPercents(
  val percent: Int = 0,
  val settled: Boolean = true,
  val starting: List<Int> = listOf(percent),
  val fishStarting: List<Int> = listOf(0),
)

// The cdr from the buffs DR announces, which come and go: haste and a chill, shown as potion effects, and a fish's
// buff, announced in chat and counted down on the action bar. Gear and skills give the rest of the cdr, which DR
// doesn't show (see ScaledCooldown).
class BuffRecovery {
  // A fish's buff. Its end is known to a tick or two from its chat line, but only to half a second from the action
  // bar, which rounds the seconds left to the nearest one. After rejoining, the action bar is all there is.
  private data class Fish(val label: String?, val percent: Int, val endsAt: Double, val slackMillis: Double)

  private var hasted = false
  private var chilled = false
  private var fish: Fish? = null

  // What each fish's buff gives, by its name on the action bar, learned from the chat lines they're eaten with
  private val fishPercents = hashMapOf(AGILITY_FISH to 10)

  private var percent = 0
  private var before = 0
  private var changedAt = Double.NEGATIVE_INFINITY

  // From the player's potion effects, both as titles arrive and each tick
  fun update(now: Double, hasted: Boolean, chilled: Boolean) {
    this.hasted = hasted
    this.chilled = chilled
    refresh(now)
  }

  // A fish's buff replaces the last one, giving cdr only if its line says so
  fun onChat(message: String, now: Double) {
    val match = FISH_BUFF.find(message) ?: return
    val percent = FISH_RECOVERY.find(match.groupValues[1])?.groupValues?.get(1)?.toInt() ?: 0
    val endsAt = now + durationMillis(match.groupValues[2], match.groupValues[3])
    fish = Fish(null, percent, endsAt, CHAT_SLACK_MILLIS)
    refresh(now)
  }

  fun onActionBar(text: String, now: Double) {
    val match = FISH_BAR.find(text) ?: return
    val label = match.groupValues[1]
    val endsAt = now + durationMillis(match.groupValues[2], match.groupValues[3])
    val known = fish
    fish = if (known != null && abs(known.endsAt - endsAt) <= BAR_SLACK_MILLIS + known.slackMillis) {
      // The buff already known, which its chat line timed more closely
      if (known.label == null) fishPercents[label] = known.percent
      known.copy(label = label)
    } else {
      Fish(label, fishPercents[label] ?: 0, endsAt, BAR_SLACK_MILLIS + TICK_MILLIS)
    }
    refresh(now)
  }

  fun at(now: Double): BuffPercents {
    refresh(now)
    val fishPercent = fish?.takeIf { now < it.endsAt }?.percent ?: 0
    // Around the fish's end, a cooldown could have been given it or not
    val endingFish = fish?.takeIf { abs(now - it.endsAt) <= it.slackMillis }
    val fishChange = endingFish?.let { if (now < it.endsAt) -it.percent else it.percent }

    val starting = LinkedHashSet<Int>()
    starting += percent
    // Packets a few milliseconds apart can land in neighbouring ticks, so a buff changing within a tick of a cooldown
    // appearing could have changed either side of its start
    if (now - changedAt <= TICK_MILLIS) starting += before
    fishChange?.let { starting += percent + it }
    val fishStarting = listOfNotNull(fishPercent, fishChange?.let { fishPercent + it })

    // DR can draw a change on the HUD a tick or two after its packet
    val settled = now - changedAt > 2 * TICK_MILLIS && endingFish == null
    return BuffPercents(percent, settled, starting.toList(), fishStarting)
  }

  // How long an agility fish's buff has left, null without one. It's known for one once its name shows on the action
  // bar, which comes with its chat line.
  fun agilityFishMillisLeft(now: Double): Double? =
    fish?.takeIf { it.label == AGILITY_FISH && now < it.endsAt }?.let { it.endsAt - now }

  // Forgets the buffs, which come back as the effects and action bar are sent again on joining. What fish give is
  // kept.
  fun reset() {
    hasted = false
    chilled = false
    fish = null
    percent = 0
    before = 0
    changedAt = Double.NEGATIVE_INFINITY
  }

  private fun refresh(now: Double) {
    fish = fish?.takeIf { now <= it.endsAt + it.slackMillis }
    val fishPercent = fish?.takeIf { now < it.endsAt }?.percent ?: 0
    val total = (if (hasted) HASTE_PERCENT else 0) + (if (chilled) CHILL_PERCENT else 0) + fishPercent
    if (total == percent) return
    before = percent
    percent = total
    changedAt = now
  }

  private fun durationMillis(minutes: String, seconds: String): Double =
    ((minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)) * 1000.0

  companion object {
    const val HASTE_PERCENT = 30
    const val CHILL_PERCENT = -30
    private const val AGILITY_FISH = "AGILITY FISH"

    private const val TICK_MILLIS = GameClock.MILLIS_PER_TICK.toDouble()
    // The chat line arrives in the tick the buff starts, and DR ends it a tick or two either side of its duration
    private const val CHAT_SLACK_MILLIS = 2 * TICK_MILLIS
    private const val BAR_SLACK_MILLIS = 500.0

    // "Fish Buff: +20% MOVEMENT SPEED, +10% COOLDOWN RECOVERY (1m)"
    private val FISH_BUFF = Regex("""^Fish Buff: (.*)\((?:(\d+)m)?\s*(?:(\d+)s)?\)\s*$""")
    private val FISH_RECOVERY = Regex("""\+(\d+)% COOLDOWN RECOVERY""")
    // "AGILITY FISH [28s]", or "[1m]"
    private val FISH_BAR = Regex("""^(.+ FISH) \[(?:(\d+)m)?\s*(?:(\d+)s)?]$""")
  }
}
