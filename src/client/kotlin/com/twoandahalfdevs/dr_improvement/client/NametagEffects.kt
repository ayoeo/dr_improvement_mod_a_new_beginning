package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.core.Holder
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffects

// The effects DR shows either side of a nametag's bar, by the icon it draws each with. Each icon is the same picture as
// the effect's own in the HUD, which DR's pack repaints for some, so the HUD's sprite can stand in for it. DR gives you
// these same effects while you have them, under its own names: hero of the village is its haste, darkness is silenced,
// and mining fatigue is low energy, for instance.
object NametagEffects {
  private val BY_ICON: Map<Int, Holder<MobEffect>> = mapOf(
    0xF300 to MobEffects.BAD_OMEN,
    0xF301 to MobEffects.WIND_CHARGED,
    0xF302 to MobEffects.TRIAL_OMEN,
    0xF303 to MobEffects.POISON,
    0xF304 to MobEffects.WEAKNESS,
    0xF305 to MobEffects.RAID_OMEN,
    0xF306 to MobEffects.HERO_OF_THE_VILLAGE,
    0xF307 to MobEffects.SPEED,
    0xF308 to MobEffects.SLOWNESS,
    0xF309 to MobEffects.RESISTANCE,
    0xF30A to MobEffects.STRENGTH,
    0xF30B to MobEffects.DARKNESS,
    0xF30C to MobEffects.LUCK,
    0xF30D to MobEffects.UNLUCK,
    0xF30E to MobEffects.REGENERATION,
    0xF30F to MobEffects.WITHER,
    0xF340 to MobEffects.LEVITATION,
    0xF341 to MobEffects.JUMP_BOOST,
    0xF342 to MobEffects.INVISIBILITY,
    0xF343 to MobEffects.GLOWING,
    0xF344 to MobEffects.NIGHT_VISION,
    0xF345 to MobEffects.BLINDNESS,
    0xF346 to MobEffects.NAUSEA,
    0xF347 to MobEffects.HASTE,
    0xF348 to MobEffects.MINING_FATIGUE,
    0xF349 to MobEffects.SATURATION,
  )

  fun effect(icon: Int): Holder<MobEffect>? = BY_ICON[icon]
}
