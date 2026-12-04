package com.twoandahalfdevs.dr_improvement.client

// How full the player's guard is, 0 to 1. Debug chat gives the guard exactly, along with the amount it started at.
// Without it, DR's health bar shows the guard as a share of max hp, and a full guard is taken as 19.5% of max hp.
class Guard {
  private var gained: Int? = null
  private var left = 0
  private var onBar: Float? = null

  // Null until DR's health bar has been read. Without debug chat, a guard over the usual full, as when max hp drops
  // under it, reads full.
  val fill: Float?
    get() {
      val share = onBar ?: return null
      val gained = gained
      val fill = when {
        share == 0f -> 0f
        gained != null && gained > 0 -> left.toFloat() / gained
        else -> share / DEFAULT_FULL_SHARE
      }
      return fill.coerceIn(0f, 1f)
    }

  fun onChat(message: String) {
    GAINED.find(message)?.let {
      gained = amount(it)
      left = amount(it)
      return
    }
    LEFT.find(message)?.let { left = amount(it) }
  }

  // The guard DR's health bar shows, as a share of max hp
  fun onBar(share: Float?) {
    share ?: return
    // It all goes at once when Divine Protection wears off
    if (share == 0f && (onBar ?: 0f) > 0f) gained = null
    onBar = share
  }

  fun reset() {
    gained = null
    left = 0
    onBar = null
  }

  companion object {
    private const val DEFAULT_FULL_SHARE = 0.195f

    private val GAINED = Regex("""\* GUARD \+([\d,]+) \*""")
    private val LEFT = Regex("""\* GUARDED [\d,]+ DMG \(([\d,]+) GUARD\) \*""")

    private fun amount(match: MatchResult) = match.groupValues[1].replace(",", "").toInt()
  }
}
