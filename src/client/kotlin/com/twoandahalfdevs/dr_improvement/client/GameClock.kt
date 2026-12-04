package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.client.Minecraft

// Time for timers that follow the game rather than the wall clock: the client ticks in which the world ran. Live, that's
// 20 a second like real time. Replays (Flashback's playback, exports and original view) run ticks at their own pace
// and freeze the world while paused, so wall-clock timers would run out between ticks there.
object GameClock {
  const val TICKS_PER_SECOND = 20
  const val MILLIS_PER_TICK = 1000L / TICKS_PER_SECOND

  var ticks = 0L
    private set

  // The same clock in milliseconds, for timers kept in milliseconds. It moves a whole tick at a time.
  val millis: Long
    get() = ticks * MILLIS_PER_TICK

  // Game time in milliseconds for the frame being drawn, partway between ticks, for animations. It uses the same
  // partial tick as the world, which stays put while the world is frozen and which Flashback sets during replays.
  fun frameMillis(): Double {
    val partialTick = Minecraft.getInstance().deltaTracker.getGameTimeDeltaPartialTick(false)
    return (ticks + partialTick) * MILLIS_PER_TICK.toDouble()
  }

  fun tick(minecraft: Minecraft) {
    // The same check vanilla uses to decide whether the world ticks this frame, settled at the start of the tick
    val level = minecraft.level
    if (level == null || level.tickRateManager().runsNormally()) {
      ticks++
    }
  }
}
