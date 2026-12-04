package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.LerpingBossEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.protocol.game.ClientboundBossEventPacket
import net.minecraft.world.BossEvent
import net.minecraft.world.effect.MobEffects
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Where the DR pack's text shader moves a glyph, from the code its text colour carries (see text.vsh in the pack).
// Red is 1 + anchor * 4 + kind, green the line's y from the anchor, blue depends on the kind.
data class HudCode(val anchor: Int, val kind: Int, val line: Int, val data: Int) {
  // A swatch's colour, as its index across both banks of the pack's swatch colours. Null for anything else.
  val swatch: Int?
    get() = when (kind) {
      KIND_SWATCH -> data and 15
      KIND_SWATCH_ALT -> 16 + (data and 15)
      else -> null
    }

  // How far down from its line what the code draws reaches: a swatch or animation as tall as the shader makes it, text
  // a line of glyphs, or a player head at twice its size
  val height: Int
    get() = when (kind) {
      KIND_SWATCH, KIND_SWATCH_ALT -> SWATCH_HEIGHTS[data shr 4]
      KIND_ANIMATION -> ANIMATION_HEIGHTS[data shr 6]
      else -> if (data and 63 in BIG_HEADS) BIG_HEAD_HEIGHT else TEXT_HEIGHT
    }

  companion object {
    const val ANCHOR_TOP = 0
    const val ANCHOR_PARTY = 1
    // The cards down the right edge of the screen: objectives, the hot zone and elite progress
    const val ANCHOR_OBJECTIVES = 2
    // The book the tab menu shows as, drawn from the tab list's header
    const val ANCHOR_TAB_BOOK = 3
    const val ANCHOR_CROSSHAIR = 4
    const val ANCHOR_HOTBAR = 5
    const val KIND_TEXT = 0
    const val KIND_SWATCH = 1
    const val KIND_ANIMATION = 2
    // A swatch in the second bank of colours
    const val KIND_SWATCH_ALT = 3

    // A swatch's height in pixels, by the index in the top four bits of its blue
    val SWATCH_HEIGHTS = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 16, 20, 24)
    // An animation's, by the animation in the top two bits of its blue
    private val ANIMATION_HEIGHTS = intArrayOf(8, 12, 6, 6)
    // Text palette entries for player heads drawn at twice their size
    private val BIG_HEADS = 60..62
    private const val BIG_HEAD_HEIGHT = 16
    private const val TEXT_HEIGHT = 9

    fun decode(rgb: Int): HudCode? {
      val red = rgb shr 16 and 0xFF
      // 21 is the red of the shadow vanilla draws under some legacy colours, so codes skip it
      if (red !in 1..25 || red == 21) return null
      val index = if (red > 21) red - 2 else red - 1
      return HudCode(index / 4, index % 4, rgb shr 8 and 0xFF, rgb and 0xFF)
    }
  }
}

// A stretch of a title's text in one style. A player head drawn as text has the id of its profile.
data class HudRun(val colour: Int?, val text: String, val head: String? = null) {
  val code: HudCode? = colour?.let(HudCode::decode)
}

// What one boss bar title draws of the player's bars, each null when the title leaves it out. The guard is a share of
// max hp.
data class HudReading(
  val energy: Float?,
  val mana: Float?,
  val health: Int?,
  val healthBarLine: Int?,
  val guard: Float? = null,
  // How full the bar is drawn, 0 to 1
  val healthFill: Float? = null,
  // Each element's colour and share of the elemental meter under the bar, in the order DR draws them. Empty while DR
  // leaves the meter out, as it does while nothing's built up.
  val buildup: List<Pair<Int, Float>> = emptyList(),
)

enum class Alignment { LAWFUL, NEUTRAL, CHAOTIC }

enum class SlotKind { ABILITY, DASH, POTION }

// One of the slots DR draws beside the hotbar. Shade is how many of the icon's 16 rows a cooldown still covers, and a
// potion slot's count is the charges written on it.
data class HotbarSlot(val kind: SlotKind, val head: String?, val shade: Int?, val count: Int?)

// The player's card in the tab menu header
data class PlayerCard(val className: String, val alignment: Alignment?)

// Neighbouring stretches in the same style joined into one, since the server can send text a character at a time
fun <S> joinRuns(pieces: List<Pair<S, String>>): List<Pair<S, String>> {
  val runs = ArrayList<Pair<S, String>>()
  for ((style, text) in pieces) {
    val last = runs.lastOrNull()
    if (last != null && last.first == style) {
      runs[runs.lastIndex] = style to last.second + text
    } else {
      runs += style to text
    }
  }
  return runs
}

object HudReader {
  // Text palette entries for the number on the health bar, a shade per bar colour over its fill and track
  private val HEALTH_NUMBER = 33..42
  // Health green, yellow and red: the numbers under the bar as hp goes up and down
  private val HEALTH_CHANGE = 29..31
  // Added to a text palette entry for that colour's shadow
  private const val SHADOW = 128
  // Lost health flashing on a 12 tall bar, as the player's was before DR made it 16 tall, and on the 16 tall one
  private val LOST_HEALTH_ANIMATIONS = setOf(0, 1)

  // The elemental meter under the bar, in swatch colours: a dark backing, the track over it, each element's buildup
  // over the track from its left end, and a highlight along the top of the buildup
  private const val METER_TRACK = 10
  private const val METER_BACKING = 11
  private const val METER_HIGHLIGHT = 12
  // Each element's swatch, painted the colour DR gives the element's buildup under a nametag: fire, ice, poison, pure,
  // shock and void
  private val ELEMENT_COLOURS = mapOf(
    7 to 0xFF5555,
    8 to 0x5555FF,
    15 to 0x00AA00,
    19 to 0xFFAA00,
    20 to 0xFFFF55,
    24 to 0xAA00AA,
  )

  // DR's effect icons are 9 tall, with the backing behind each and the count in its corner within that
  private const val EFFECT_ROW_HEIGHT = 9

  private val LEVEL = Regex("""Level \d+""")

  // Widths are of the health bar's pieces, in pixels
  fun read(runs: List<HudRun>, glyphs: HudGlyphs, width: (Int) -> Int): HudReading {
    var energy: Float? = null
    var mana: Float? = null
    // The number can come in pieces, split where the bar's fill ends as each side is shaded to stand out
    val healthDigits = StringBuilder()

    for (run in runs) {
      for (codePoint in run.text.codePoints().toArray()) {
        // A ring is its track glyph with the fill glyph over it
        glyphs.energyFill[codePoint]?.let { energy = max(energy ?: 0f, it) }
        glyphs.manaFill[codePoint]?.let { mana = max(mana ?: 0f, it) }
      }

      val code = run.code
      if (code != null && isHealthNumber(code) && code.data and SHADOW == 0) {
        healthDigits.append(run.text.filter(Char::isDigit))
      }
    }

    val healthBarLine = barLine(runs, glyphs)
    val guard = healthBarLine?.let { guardShare(runs, glyphs, it, width) }
    val fill = healthBarLine?.let { healthFill(runs, glyphs, it, width) }
    val buildup = healthBarLine?.let { buildup(runs, glyphs, it, width) } ?: emptyList()
    return HudReading(energy, mana, healthDigits.toString().toIntOrNull(), healthBarLine, guard, fill, buildup)
  }

  // The line of the top health bar a title draws. Each bar at the top of the screen comes in a title of its own, with
  // the player's above any other, like a boss's.
  private fun barLine(runs: List<HudRun>, glyphs: HudGlyphs): Int? = runs.mapNotNull { run ->
    val code = run.code ?: return@mapNotNull null
    code.line.takeIf { code.anchor == HudCode.ANCHOR_TOP && run.text.codePoints().anyMatch { it in glyphs.healthBar } }
  }.minOrNull()

  // The guard over the player's bar, as a share of max hp: it's drawn as wide a share of the bar's track
  private fun guardShare(runs: List<HudRun>, glyphs: HudGlyphs, healthBarLine: Int, width: (Int) -> Int): Float? {
    var track = 0
    var guard = 0
    for (run in runs) {
      val code = run.code ?: continue
      if (code.anchor != HudCode.ANCHOR_TOP || code.line != healthBarLine) continue
      for (codePoint in run.text.codePoints().toArray()) {
        if (codePoint in glyphs.barTrack) track += width(codePoint)
        if (codePoint in glyphs.guard) guard += width(codePoint)
      }
    }
    return if (track > 0) guard.toFloat() / track else null
  }

  // The share of the bar's track its health fills, as the guard's is worked out
  private fun healthFill(runs: List<HudRun>, glyphs: HudGlyphs, healthBarLine: Int, width: (Int) -> Int): Float? {
    var track = 0
    var fill = 0
    for (run in runs) {
      val code = run.code ?: continue
      if (code.anchor != HudCode.ANCHOR_TOP || code.line != healthBarLine) continue
      for (codePoint in run.text.codePoints().toArray()) {
        if (codePoint in glyphs.barTrack) track += width(codePoint)
        if (codePoint in glyphs.healthFill) fill += width(codePoint)
      }
    }
    return if (track > 0) fill.toFloat() / track else null
  }

  // The elemental meter under a bar on [barLine]: each element's share of the track its buildup covers. Neighbouring
  // pieces of one colour are one element's.
  private fun buildup(
    runs: List<HudRun>,
    glyphs: HudGlyphs,
    barLine: Int,
    width: (Int) -> Int,
  ): List<Pair<Int, Float>> {
    var track = 0
    val built = ArrayList<Pair<Int, Int>>()
    for (run in runs) {
      val code = run.code ?: continue
      if (!isMeter(code, barLine)) continue
      val pixels = run.text.codePoints().toArray().sumOf { if (it in glyphs.strip) width(it) else 0 }
      val elementColour = ELEMENT_COLOURS[code.swatch]
      when {
        code.swatch == METER_TRACK -> track += pixels
        elementColour != null -> {
          val previous = built.lastOrNull()
          if (previous?.first == elementColour) {
            built[built.lastIndex] = elementColour to previous.second + pixels
          } else {
            built += elementColour to pixels
          }
        }
      }
    }
    if (track == 0) return emptyList()
    return built.map { (elementColour, pixels) -> elementColour to pixels.toFloat() / track }
  }

  // Which code points of each run to blank: DR's rings and the player's health bar, with the number and flash drawn
  // on that bar, the region tab above it, and the hp changes and elemental meter under it. The overlay draws the bar,
  // meter and rings in their place. The effects DR shows under the bar go too, and the popup at the crosshair when
  // energy runs out.
  fun hidden(runs: List<HudRun>, glyphs: HudGlyphs, healthBarLine: Int?): List<(Int) -> Boolean> {
    val titlesBar = barLine(runs, glyphs)
    // Another bar's title, like a boss's, keeps its number, flash, meter and anything under it
    val playersBar = titlesBar == null || titlesBar == healthBarLine
    val effectRows = if (playersBar) effectRows(runs, glyphs) else emptyList()
    return runs.map { run ->
      val code = run.code
      val aboveBar = code != null && healthBarLine != null && code.line < healthBarLine
      val onBar = code != null && playersBar && (isHealthNumber(code) || isHealthChange(code) || isLostHealth(code))
      // The meter comes in the title with the bar it's under
      val meter = code != null && titlesBar != null && titlesBar == healthBarLine && isMeter(code, titlesBar)
      val effects = code != null && code.anchor == HudCode.ANCHOR_TOP && effectRows.any { code.line in it }
      when {
        // Besides the rings, DR's only text at the crosshair is the popup. The spaces placing them stay.
        code != null && code.anchor == HudCode.ANCHOR_CROSSHAIR -> { codePoint: Int -> !glyphs.isSpace(codePoint) }
        code == null || code.anchor != HudCode.ANCHOR_TOP -> glyphs::isRing
        onBar || aboveBar || meter || effects -> { _: Int -> true }
        code.line == healthBarLine -> { codePoint: Int -> codePoint in glyphs.healthBar || glyphs.isRing(codePoint) }
        else -> glyphs::isRing
      }
    }
  }

  // The slots beside the hotbar, from the order DR writes them in: each slot's frame, then its icon and any cooldown
  // shade over it, with the potion slot's charges written straight after, and every slot's key label after all the
  // slots. Null when the title doesn't draw them.
  fun hotbar(runs: List<HudRun>, glyphs: HudGlyphs): List<HotbarSlot>? {
    val slots = ArrayList<SlotParts>()
    for (run in runs) {
      val code = run.code ?: continue
      if (code.anchor != HudCode.ANCHOR_HOTBAR) continue
      val drawn = run.text.codePoints().toArray().filterNot(glyphs::isSpace)
      if (drawn.isEmpty()) continue

      // A frame comes in two halves, both before what's in the slot
      if (drawn.any { it in glyphs.slotFrame }) {
        if (slots.lastOrNull()?.hasContent != false) slots += SlotParts()
        continue
      }
      val slot = slots.lastOrNull() ?: continue
      when {
        run.head != null -> slot.head = run.head
        code.kind == HudCode.KIND_SWATCH || code.kind == HudCode.KIND_SWATCH_ALT -> {
          slot.shadeRows += code.line until code.line + HudCode.SWATCH_HEIGHTS[code.data shr 4]
        }
        drawn.any { it in glyphs.dash } -> slot.kind = SlotKind.DASH
        drawn.any { it in glyphs.potion } -> slot.kind = SlotKind.POTION
        code.kind == HudCode.KIND_TEXT -> {
          if (slot.kind == SlotKind.POTION && !slot.written) {
            val digits = drawn.filter(Character::isDigit)
            slot.count = digits.joinToString("", transform = Character::toString).toIntOrNull()
          }
          slot.written = true
        }
      }
    }
    return if (slots.isEmpty()) null else slots.mapNotNull(SlotParts::toSlot)
  }

  private class SlotParts {
    var kind: SlotKind? = null
    var head: String? = null
    // The rows each strip of a cooldown's shade covers
    val shadeRows = ArrayList<IntRange>()
    var count: Int? = null
    // Whether text has followed it yet: a potion slot's charges come first, ahead of the labels
    var written = false

    val hasContent: Boolean get() = kind != null || head != null || shadeRows.isNotEmpty()

    fun toSlot(): HotbarSlot? {
      val kind = kind ?: SlotKind.ABILITY.takeIf { head != null } ?: return null
      val shade = if (shadeRows.isEmpty()) null else shadeRows.maxOf { it.last } - shadeRows.minOf { it.first } + 1
      return HotbarSlot(kind, head, shade, count)
    }
  }

  // The card reads name, alignment, class icon, class and level, each its own run
  fun playerCard(runs: List<HudRun>): PlayerCard? {
    val visible = runs.map { run -> run.text.filter { it !in '\uE000'..'\uF8FF' && it != '\uFFFC' }.trim() }
    val level = visible.indexOfFirst(LEVEL::matches)
    if (level < 0) return null

    val beforeLevel = visible.subList(0, level).filter { it.isNotEmpty() }
    val className = beforeLevel.lastOrNull() ?: return null
    val alignment = beforeLevel.firstNotNullOfOrNull { text ->
      Alignment.entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
    }
    return PlayerCard(className, alignment)
  }

  // The lines a title's rows of effect icons take
  private fun effectRows(runs: List<HudRun>, glyphs: HudGlyphs): List<IntRange> = runs.mapNotNull { run ->
    val code = run.code ?: return@mapNotNull null
    val hasIcon = code.anchor == HudCode.ANCHOR_TOP && run.text.codePoints().anyMatch { it in glyphs.effect }
    if (hasIcon) code.line until code.line + EFFECT_ROW_HEIGHT else null
  }

  private fun isMeter(code: HudCode, barLine: Int): Boolean {
    val swatch = code.swatch ?: return false
    val meterColour =
      swatch == METER_TRACK || swatch == METER_BACKING || swatch == METER_HIGHLIGHT || swatch in ELEMENT_COLOURS
    return code.anchor == HudCode.ANCHOR_TOP && code.line > barLine && meterColour
  }

  private fun isHealthNumber(code: HudCode) =
    code.anchor == HudCode.ANCHOR_TOP && code.kind == HudCode.KIND_TEXT && code.data and 63 in HEALTH_NUMBER

  private fun isHealthChange(code: HudCode) = code.kind == HudCode.KIND_TEXT && code.data and 63 in HEALTH_CHANGE

  private fun isLostHealth(code: HudCode) =
    code.kind == HudCode.KIND_ANIMATION && code.data shr 6 in LOST_HEALTH_ANIMATIONS
}

// The player's bars as DR's boss bar titles last drew them
class HudState {
  private val energies = HashMap<UUID, Float>()
  private val manas = HashMap<UUID, Float>()
  // The health bars at the top of the screen by the title drawing each
  private val healthBars = HashMap<UUID, HealthBar>()

  private data class HealthBar(
    val line: Int,
    val health: Int?,
    val fill: Float?,
    val guard: Float?,
    val buildup: List<Pair<Int, Float>>,
  )

  // The player's bar is the topmost one, so this is the top line a bar's been seen on, kept from title to title in
  // case the region tab ever comes without the bar it sits above
  var healthBarLine: Int? = null
    private set

  private val playersBar: HealthBar?
    get() = healthBarLine?.let { line -> healthBars.values.firstOrNull { it.line == line } }

  // DR leaves a ring out while it's full
  val energy: Float get() = energies.values.firstOrNull() ?: 1f
  val mana: Float get() = manas.values.firstOrNull() ?: 1f
  val health: Int? get() = playersBar?.health
  val healthFill: Float? get() = playersBar?.fill
  val guard: Float? get() = playersBar?.guard
  val buildup: List<Pair<Int, Float>> get() = playersBar?.buildup ?: emptyList()

  fun update(bar: UUID, reading: HudReading) {
    energies.store(bar, reading.energy)
    manas.store(bar, reading.mana)
    val line = reading.healthBarLine
    healthBars.store(bar, line?.let {
      HealthBar(it, reading.health, reading.healthFill, reading.guard, reading.buildup)
    })
    line?.let { healthBarLine = min(healthBarLine ?: it, it) }
  }

  fun remove(bar: UUID) {
    energies.remove(bar)
    manas.remove(bar)
    healthBars.remove(bar)
  }

  fun clearBars() {
    energies.clear()
    manas.clear()
    healthBars.clear()
  }

  fun reset() {
    clearBars()
    healthBarLine = null
  }

  private fun <V : Any> HashMap<UUID, V>.store(bar: UUID, value: V?) {
    if (value == null) remove(bar) else put(bar, value)
  }
}

// DR draws its HUD as text in invisible boss bars. This reads the player's bars from it and blanks the parts the
// overlay draws instead.
object DrHud {
  // Overhealth tops out at 30% of max hp, which DR sends as that share of vanilla's 20
  private const val FULL_OVERHEALTH = 6f
  private const val FULL_BAR = 20

  private val state = HudState()
  private val guard = Guard()
  private val cooldowns = HotbarCooldowns()
  private val buffs = BuffRecovery()

  val mana: Float get() = state.mana
  val health: Int? get() = state.health
  val healthFill: Float? get() = state.healthFill
  val buildup: List<Pair<Int, Float>> get() = state.buildup

  // Null until DR's slots beside the hotbar are seen
  val potionCharges: Int? get() = cooldowns.potions

  fun abilityCooldown(now: Double): HotbarCooldowns.Cooldown? = cooldowns.ability(now)

  fun potionRechargeMillis(now: Double): Double? = cooldowns.potionRechargeMillis(now)

  // Whether DR's slots beside the hotbar have been seen since joining
  val hotbarSeen: Boolean get() = cooldowns.seen

  fun dashCooldown(now: Double): HotbarCooldowns.Cooldown? = cooldowns.dash(now)

  fun agilityFishMillisLeft(now: Double): Double? = buffs.agilityFishMillisLeft(now)

  // The player cast their class ability, by the name DR gives it
  fun onCast(ability: String) {
    cooldowns.onCast(GameClock.millis.toDouble(), CooldownKind.ability(ability))
  }

  // Each tick, before the clock moves on, so a buff's effect changing is placed in the tick its packet came in
  fun tick() {
    updateBuffs(GameClock.millis.toDouble())
  }

  // From the tab menu header, which DR refreshes every few seconds
  var alignment: Alignment? = null
    private set

  // Scaled so the hearts fill at full overhealth, while DR's hp is known
  @JvmStatic
  fun absorption(vanilla: Float): Float =
    if (state.health == null) vanilla else min(vanilla * FULL_BAR / FULL_OVERHEALTH, FULL_BAR.toFloat())

  // DR sets armor to the guard in steps of 5% of max hp. The armor bar shows the guard read more closely instead,
  // full at a full guard.
  @JvmStatic
  fun armor(vanilla: Int): Int = guard.fill?.let { (it * FULL_BAR).roundToInt() } ?: vanilla

  fun onChat(message: String) {
    guard.onChat(message)
    buffs.onChat(message, GameClock.millis.toDouble())
    cooldowns.onChat(message)
  }

  @JvmStatic
  fun onActionBar(text: Component) {
    buffs.onActionBar(text.string, GameClock.millis.toDouble())
  }

  // The server set an entity's synced data, which for the player includes whether DR has them spinning from a dash
  @JvmStatic
  fun onEntityData(entityId: Int) {
    val player = Minecraft.getInstance().player ?: return
    if (entityId == player.id) cooldowns.onSpin(GameClock.millis.toDouble(), player.isAutoSpinAttack)
  }

  @JvmStatic
  fun onBossEvent(packet: ClientboundBossEventPacket, events: Map<UUID, LerpingBossEvent>) {
    packet.dispatch(object : ClientboundBossEventPacket.Handler {
      override fun add(
        id: UUID,
        name: Component,
        progress: Float,
        color: BossEvent.BossBarColor,
        overlay: BossEvent.BossBarOverlay,
        darkenScreen: Boolean,
        playMusic: Boolean,
        createWorldFog: Boolean,
      ) {
        events[id]?.let(::onTitle)
      }

      override fun updateName(id: UUID, name: Component) {
        events[id]?.let(::onTitle)
      }

      override fun remove(id: UUID) {
        state.remove(id)
        publishEnergy()
      }
    })
  }

  // Vanilla drops every bar at once without a packet for each
  @JvmStatic
  fun onBarsCleared() {
    state.clearBars()
    publishEnergy()
  }

  @JvmStatic
  fun onTabHeader(header: Component) {
    val card = HudReader.playerCard(HudTitles.runsOf(header).map { it.run })
    clas = card?.className ?: "???"
    alignment = card?.alignment
  }

  fun reset() {
    alignment = null
    state.reset()
    guard.reset()
    cooldowns.reset()
    buffs.reset()
  }

  private fun onTitle(event: LerpingBossEvent) {
    val glyphs = HudFont.glyphs
    val runs = HudTitles.runsOf(event.name)
    val hudRuns = runs.map { it.run }
    val now = GameClock.millis.toDouble()

    state.update(event.id, HudReader.read(hudRuns, glyphs, ::pieceWidth))
    guard.onBar(state.guard)
    updateBuffs(now)
    HudReader.hotbar(hudRuns, glyphs)?.let { cooldowns.update(it, now, buffs.at(now)) }
    publishEnergy()

    // Only while the overlay draws its own bars in their place
    if (OverlayShader.isActive) {
      HudTitles.blank(runs, HudReader.hidden(hudRuns, glyphs, state.healthBarLine), glyphs)?.let(event::setName)
    }
  }

  // DR shows haste as vanilla's hero of the village effect, and a chill as its wind charged effect
  private fun updateBuffs(now: Double) {
    val player = Minecraft.getInstance().player ?: return
    buffs.update(now, player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE), player.hasEffect(MobEffects.WIND_CHARGED))
  }

  private fun publishEnergy() {
    val energy = state.energy
    if (energy == latestEnergy) return

    prevEnergy = latestEnergy
    latestEnergy = energy
    energyUpdated = true
  }

  // A bitmap glyph advances a pixel past its width
  private fun pieceWidth(codePoint: Int): Int =
    Minecraft.getInstance().font.width(FormattedText.of(Character.toString(codePoint), HudTitles.HUD_STYLE)) - 1
}
