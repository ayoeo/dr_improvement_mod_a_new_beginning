package com.twoandahalfdevs.dr_improvement.client

import com.twoandahalfdevs.dr_improvement.mixin.ItemCooldownEntryAccessor
import com.twoandahalfdevs.dr_improvement.mixin.ItemCooldownManagerAccessor
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.PotionItem
import java.math.RoundingMode
import kotlin.math.*

@JvmField
var lastClickTime = 0L

// Full until DR draws its energy ring, which it leaves out while energy is full
var latestEnergy = 1f
var prevEnergy = 1f

// Set when a new energy value arrives. The slide to it starts on the next frame drawn, since packets are handled
// before that frame's ticks run and its game time isn't settled yet.
var energyUpdated = false
private var energySlideStart = 0.0
var clas = "???"

fun interpolatedEnergy(): Float {
  val energyDelta: Float = latestEnergy - prevEnergy

  val now = GameClock.frameMillis()
  if (energyUpdated) {
    energyUpdated = false
    energySlideStart = now
  }
  val deltaTimeMs = (now - energySlideStart).toFloat()

  // If we're going up, interpolate slower
  return if (energyDelta > 0f) {
    (prevEnergy + energyDelta * (deltaTimeMs / 50f).coerceIn(0f, 1f)).pow(1.3f)
  } else {
    (prevEnergy + energyDelta * (deltaTimeMs / 10f).coerceIn(0f, 1f)).pow(1.3f)
  }
}

lateinit var INSTANCE: DrImprovementModClient

fun resetWorldState() {
  lastClickTime = 0L

  latestEnergy = 1f
  prevEnergy = 1f
  energyUpdated = false
  clas = "???"

  DrHud.reset()
  ClickLock.reset()
}

class DrImprovementModClient : ClientModInitializer, ClientTickEvents.EndTick {
  override fun onInitializeClient() {
    INSTANCE = this
    ModConfig.load()
    OverlayShader.init()
    MovablePanels.init()
    NametagBars.init()
    HudFont.init()
    Keybinds.init()
    SetExport.init()
    ClientTickEvents.END_CLIENT_TICK.register(this)
    ClientPlayConnectionEvents.INIT.register { _, _ -> onConnectionChange() }
    ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> onConnectionChange() }

    HudElementRegistry.addLast(
      Identifier.fromNamespaceAndPath(
        "dr_improvement_mod",
        "latency_flash"
      )
    ) { context: GuiGraphicsExtractor, _: DeltaTracker ->
      if (!ModConfig.settings.showLatencyFlash) {
        return@addLast
      }

      val timeSinceClick = System.currentTimeMillis() - lastClickTime

      if (timeSinceClick in 0 until 100) {
        val client = Minecraft.getInstance()
        val width = client.window.guiScaledWidth
        val height = client.window.guiScaledHeight

        context.fill(0, 0, width, height, 0xFFFFFFFF.toInt())
      }
    }

    HudElementRegistry.attachElementAfter(
      VanillaHudElements.CROSSHAIR,
      Identifier.fromNamespaceAndPath("dr_improvement_mod", "click_lock")
    ) { context: GuiGraphicsExtractor, _: DeltaTracker ->
      ClickLock.extractIndicator(context)
    }

    HudElementRegistry.attachElementBefore(
      VanillaHudElements.MISC_OVERLAYS,
      Identifier.fromNamespaceAndPath("dr_improvement_mod", "overlay_shader")
    ) { context: GuiGraphicsExtractor, _: DeltaTracker ->
      OverlayShader.extract(context)
    }

    HudElementRegistry.addFirst(
      Identifier.fromNamespaceAndPath(
        "dr_improvement_mod",
        "dr_info"
      )
    ) { context: GuiGraphicsExtractor, _: DeltaTracker ->
      renderInfo(context)
    }
  }

  private fun onConnectionChange() {
    resetWorldState()
    ownCast = null
  }

  fun renderInfo(context: GuiGraphicsExtractor) {
    val minecraft = Minecraft.getInstance()
    val xCenter = minecraft.window.guiScaledWidth / 2
    val yCenter = minecraft.window.guiScaledHeight / 2
    val textRenderer = minecraft.font

    val xOffset = 8
    val textColor = 0x8CFFFFFF.toInt()
    val xOffsetBottom = 12
    // The lines above and below the crosshair sit this far clear of the energy arcs and mana bar the overlay draws
    // there, which are sized in gui pixels like the text, so they never meet at any resolution or gui scale
    val textGap = 4
    val glyphHeight = textRenderer.lineHeight - 1
    val abilPotsY = yCenter - ceil(OverlayShader.ENERGY_ARC_REACH).toInt() - textGap - glyphHeight
    val combatY = yCenter + ceil(OverlayShader.MANA_BAR_BOTTOM).toInt() + textGap
    // Below the combat timers, with 2px between
    val dashTop = combatY + textRenderer.lineHeight + 1

    // Bolts!!! Above the cooldown and potions, opposite the dash below the combat timers, with 2px between
    val boltsBottom = abilPotsY - 2
    val bolts = minecraft.player?.let { CrossbowBolts.loaded(it.offhandItem) }
    val showBolts = ModConfig.settings.showCrossbowBolts && bolts != null
    if (showBolts) {
      HudIcons.extractAbove(
        context,
        textRenderer,
        HudIcons.ARROW,
        bolts.toString(),
        CrossbowBolts.countColor(bolts),
        xCenter,
        boltsBottom,
      )
    }

    // Agility fish!!! Above the bolts with 2px between, or in their place without them
    val fishStr = fishStr
    if (fishStr != null) {
      val bottom = if (showBolts) boltsBottom - HudIcons.height(textRenderer) - 2 else boltsBottom
      HudIcons.extractAbove(context, textRenderer, HudIcons.COOKED_FISH, fishStr, fishColor, xCenter, bottom)
    }

    // Potions!!!
    if (ModConfig.settings.showPotionInfo) {
      context.text(
        textRenderer,
        potsStr,
        xCenter + xOffset,
        abilPotsY,
        potsStrColor.toInt(),
        true,
      )
    }

    // Cooldown!!!
    if (ModConfig.settings.showCooldownInfo) {
      context.text(
        textRenderer,
        cdStr,
        xCenter - minecraft.font.width(cdStr) - xOffset,
        abilPotsY,
        textColor,
        true,
      )
    }

    val probablyCombatTimer =
      (combatTimer - (GameClock.millis - lastUpdatedCombatTime) / 1000.0).coerceAtLeast(
        0.0
      )

    val probablyBonusTimer =
      (bonusTimer - (GameClock.millis - lastUpdatedBonusTime) / 1000.0).coerceAtLeast(
        0.0
      )

    val combatStr = if (probablyCombatTimer > 0) "§c${
      probablyCombatTimer.toBigDecimal().setScale(1, RoundingMode.UP).toDouble()
    }s" else "§a:)"

    val combatstrWidth = minecraft.font.width(combatStr)
    if (ModConfig.settings.showCombatInfo) {
      context.text(
        textRenderer,
        combatStr,
        xCenter - (if (clas.contains("Rogue") && ModConfig.settings.showRogueInfo) combatstrWidth + xOffsetBottom else combatstrWidth / 2),
        combatY,
        textColor,
        true,
      )
    }

    val bonusStr = if (probablyCombatTimer <= 0) {
      "§a(:"
    } else {
      if (probablyBonusTimer > 0) "§a${
        probablyBonusTimer.toBigDecimal().setScale(1, RoundingMode.UP).toDouble()
      }s" else "§c):"
    }

    if (clas.contains("Rogue") && ModConfig.settings.showRogueInfo) {
      val bonusStrWidth = minecraft.font.width(bonusStr)
      val xPos = if (ModConfig.settings.showCombatInfo) {
        xCenter + xOffsetBottom
      } else {
        xCenter - bonusStrWidth / 2
      }

      context.text(
        textRenderer,
        bonusStr,
        xPos,
        combatY,
        textColor,
        true,
      )
    }

    // Dash!!!
    val dashStr = dashStr
    if (ModConfig.settings.showDashInfo && dashStr != null) {
      HudIcons.extractBelow(context, textRenderer, HudIcons.DASH, dashStr, dashColor, xCenter, dashTop)
    }

    // Debuffs!!! Beside the arcs, between the lines of text above and below them, and slowness under the dash with 2px
    // between. Slowness keeps its spot while the dash is turned on, even before DR's slots show up and the dash with
    // them, and takes the dash's spot while it's off.
    val player = minecraft.player
    if (ModConfig.settings.crosshairPotionHud && player != null) {
      val slownessTop = if (ModConfig.settings.showDashInfo) dashTop + HudIcons.height(textRenderer) + 2 else dashTop
      CrosshairEffects.extract(context, player, xCenter, abilPotsY + glyphHeight, combatY, slownessTop)
    }
  }

  private var totalPots = 0

  private var cdStr = ""
  // Null until DR's slots beside the hotbar show up, as the dash's icon is from its pack
  private var dashStr: String? = null
  private var dashColor = 0
  // Only in the agility fish buff's last few seconds, as a warning that it's running out
  private var fishStr: String? = null
  private var potsStr = ""
  private var potsStrColor = 0x8CFFFFFF

  private val fishWarningMillis = 5_000.0
  // The potion counter's orange for running low
  private val fishColor = 0xFF8E38

  private val abilityReg = """(.*) has activated The Fast""".toRegex()
  private val debugDmg = """[0-9]+ \S*DMG -> (.+) \[[0-9]+ HP]|-[0-9]+ \S*HP \((.+)\)""".toRegex()

  // Falling doesn't put you in combat, but every other kind of damage does (drowning, fire, lava, wither...)
  private val notRealCombat = listOf("FALL")
  private val reflectReg = """^\s*\*\s+(OPPONENT\s+)?REFLECTED\b""".toRegex()

  // Taking a hit on your guard ("* GUARDED 4 DMG (5184 GUARD) *") puts you in combat, and so does your hit landing on
  // their guard ("* OPPONENT GUARDED (X) *", which comes without a damage line). Dodged, plain blocked ("* BLOCKED *")
  // and reflected hits don't.
  private val guardBlockReg = """^\s*\*\s+GUARDED [0-9]+ DMG \([0-9]+ GUARD\)""".toRegex()
  private val opponentGuardedReg = """^\s*\*\s+OPPONENT GUARDED\b""".toRegex()

  // Lines that come between the lines of a hit without starting combat themselves: absorption, the damage a reflect
  // deals ("N DMG (Reflect) -> X") and the damage your own reflected hit does to you ("-N HP (X's Reflect)")
  private val hitDetailReg = """^\+[0-9]+ \S*HP \(Absorption\)|DMG \(Reflect\) ->|HP \(.+'s Reflect\)""".toRegex()

  // A hit's lines arrive together, within a couple of milliseconds. Game time moves a tick at a time, so this is the
  // same or the next tick.
  private val hitLinesWithinMillis = 50L

  // The fall damage message comes one round trip and at most a server tick after landing, with
  // room for a worse connection. That's within 3 ticks of game time.
  private val fallBlockWithinMillis = 150L
  private val anyActiveStartReg =
    """^([^:]+) has activated (The Fast|Berserk|Divine Protection|Death's Grasp)""".toRegex()

  // The player's last class ability cast, by the name DR gives it, and when
  private var ownCast: Pair<String, Long>? = null

  private val combatBonusTime
    get() = 4 + 0.5 * ModConfig.settings.justMyNaturePoints

  // PvP, PvM and PvE combat all last the same, and Shadowmeld shortens them for Rogues
  private val baseCombatTime = 5.0
  private val combatTime: Double
    get() = if (clas.contains("Rogue")) {
      baseCombatTime * (1.0 - ModConfig.settings.shadowmeldPoints * 0.02)
    } else {
      baseCombatTime
    }

  private fun durationFromAbility(ability: String?) = when (ability) {
    "The Fast" -> 8
    "Berserk" -> 10
    "Divine Protection" -> 10
    "Death's Grasp" -> 5
    else -> null
  }

  private fun isPotion(stack: ItemStack): Boolean {
    if (stack.isEmpty) return false
    return stack.item is PotionItem
  }

  // Green when every charge is there, then yellow, orange, and red when out
  private fun potionCountColor(available: Int): Int = when {
    available >= HotbarCooldowns.MAX_POTIONS -> 0x52FF80
    available >= 3 -> 0xEEFF6B
    available >= 1 -> 0xFF8E38
    else -> 0xFA5043
  }

  private fun vanillaPotionCooldownSecs(player: Player): Int? {
    val cooldownManager = player.cooldowns
    val cooldownAccessor = cooldownManager as ItemCooldownManagerAccessor
    val potionStacks = sequenceOf(
      player.inventory.nonEquipmentItems.asSequence(),
      sequenceOf(player.offhandItem),
    ).flatten()

    potionStacks.forEach { stack ->
      if (!isPotion(stack) || !cooldownManager.isOnCooldown(stack)) return@forEach

      val group = cooldownManager.getCooldownGroup(stack)
      val cooldown = cooldownAccessor.getCooldowns()[group] as? ItemCooldownEntryAccessor ?: return@forEach
      val remainingTicks = (cooldown.getEndTime() - cooldownAccessor.getTickCount()).coerceAtLeast(1)
      return ceil(remainingTicks / 20.0).toInt()
    }

    return null
  }

  // Combat tracking stuff
  var lastUpdatedBonusTime = GameClock.millis
  var lastUpdatedCombatTime = GameClock.millis
  var bonusTimer = 0.0
  var combatTimer = 0.0

  private class CombatState(
    val lastUpdatedBonusTime: Long,
    val lastUpdatedCombatTime: Long,
    val bonusTimer: Double,
    val combatTimer: Double,
  )

  // The combat state from before the hit DR is describing. A hit can take a guard block, then the damage that got
  // through it, with absorption and reflect lines in between. "* REFLECTED *" or "* OPPONENT REFLECTED (X) *" right
  // after means it was reflected, which shouldn't put you in combat, so the reflect restores this.
  private var beforeHit: CombatState? = null
  private var hitStartedAt = 0L

  // A guarded hit whose damage line may still follow as part of the same hit
  private var hitAwaitingDamage = false

  // When you last landed from a fall that hurts. Guard absorbs fall damage too, and its block line doesn't say what
  // the hit was, but a fall doesn't put you in combat.
  private var damagingFallAt = 0L

  fun onDamagingFall() {
    damagingFallAt = GameClock.millis
  }

  fun onChatMessage(msg: String) {
    DrHud.onChat(msg)

    val now = GameClock.millis
    val currentHit = beforeHit?.takeIf { now - hitStartedAt <= hitLinesWithinMillis }

    // If we reflect, we're not really in combat
    if (reflectReg.containsMatchIn(msg)) {
      if (currentHit != null) {
        lastUpdatedBonusTime = currentHit.lastUpdatedBonusTime
        lastUpdatedCombatTime = currentHit.lastUpdatedCombatTime
        bonusTimer = currentHit.bonusTimer
        combatTimer = currentHit.combatTimer
      }
      beforeHit = null
      return
    }

    if (hitDetailReg.containsMatchIn(msg)) return

    // Hitting anything, getting hurt by anything but a fall, or a hit landing on either side's guard
    var guardBlock = guardBlockReg.containsMatchIn(msg)
    if (guardBlock && now - damagingFallAt <= fallBlockWithinMillis) {
      // One fall is one hit
      damagingFallAt = 0L
      guardBlock = false
    }
    val guarded = guardBlock || opponentGuardedReg.containsMatchIn(msg)
    val dmgMatches = if (guarded) null else debugDmg.find(msg)
    val hurtByFall = dmgMatches != null && dmgMatches.groupValues[1].isEmpty() && dmgMatches.groupValues[2] in notRealCombat
    if (hurtByFall) {
      damagingFallAt = 0L
    }
    if (guarded || (dmgMatches != null && !hurtByFall)) {
      // Damage that got through a guard is the same hit, anything else starts the next one
      if (currentHit == null || guarded || !hitAwaitingDamage) {
        beforeHit = CombatState(lastUpdatedBonusTime, lastUpdatedCombatTime, bonusTimer, combatTimer)
        hitStartedAt = now
      }
      hitAwaitingDamage = guarded
      enterCombat(now)
      return
    }

    beforeHit = null
    onOtherChatMessage(msg)
  }

  private fun enterCombat(now: Long) {
    val probablyCombatTimer =
      (combatTimer - (now - lastUpdatedCombatTime) / 1000.0).coerceAtLeast(
        0.0
      )

    // COMBAT BONUS WHOAHHO
    if (probablyCombatTimer <= 0.0) {
      lastUpdatedBonusTime = now
      bonusTimer = combatBonusTime
    }

    lastUpdatedCombatTime = now
    combatTimer = combatTime
  }

  private fun onOtherChatMessage(msg: String) {
    val minecraft = Minecraft.getInstance()
    val ownName = minecraft.player?.name?.string ?: return
    val activeStartMatches = anyActiveStartReg.find(msg)
    if (activeStartMatches != null && ChatNames.names(activeStartMatches.groupValues[1], ownName)) {
      val abil = activeStartMatches.groupValues[2]
      ownCast = Pair(abil, GameClock.millis)
      DrHud.onCast(abil)
    }

    val abilMatches = abilityReg.find(msg)
    val matches = abilMatches?.groupValues?.getOrNull(1)
    if (matches != null && ChatNames.names(matches, ownName)) {
      // Ability does NOT take us out of combat now
      lastUpdatedBonusTime = GameClock.millis
      bonusTimer = combatBonusTime
    }
  }

  override fun onEndTick(mc: Minecraft) {
    DrHud.tick()
    GameClock.tick(mc)
    Keybinds.tick(mc)
    SetExport.tick(mc)

    val minecraft = Minecraft.getInstance()
    val player = minecraft.player ?: return
    val now = GameClock.millis

    val vanillaPotCd = vanillaPotionCooldownSecs(player)

    val potionStacks = sequenceOf(
      player.inventory.nonEquipmentItems.asSequence(),
      sequenceOf(player.offhandItem),
    ).flatten()
    totalPots = potionStacks.filter(::isPotion).sumOf { it.count }

    // DR shows its potion charges, and the time to the next one, on a slot beside the hotbar
    val usablePots = (DrHud.potionCharges ?: HotbarCooldowns.MAX_POTIONS).coerceAtMost(totalPots)
    potsStrColor = 0x8C000000L or potionCountColor(usablePots).toLong()
    potsStr = "$usablePots / $totalPots"
    val rechargeSecs = DrHud.potionRechargeMillis(now.toDouble())?.let { ceil(it / 1000).toInt() }
    val displayedPotCd = vanillaPotCd ?: rechargeSecs
    val potCdColor = if (vanillaPotCd != null) "§c" else "§7"
    if (displayedPotCd != null) {
      potsStr += " $potCdColor(${displayedPotCd}s)"
    }

    // The ability counts down while it's active, then through its cooldown on DR's slot. The cooldown is unknown until
    // DR's shades have shown the cdr from gear and skills, usually in the first dash since the game started.
    val activeSecs = activeSecsLeft(now)
    val cooldown = DrHud.abilityCooldown(now.toDouble())
    cdStr = when {
      activeSecs != null -> "§a${activeSecs}s"
      cooldown == null -> "§aReady"
      else -> "§c${cooldown.remainingMillis?.let { ceil(it / 1000).toInt() } ?: "?"}s"
    }

    // A dash cools down in a few seconds, so it's to a tenth of one
    val dash = DrHud.dashCooldown(now.toDouble())
    dashStr = when {
      !DrHud.hotbarSeen -> null
      dash == null -> "Ready"
      else -> "${dash.remainingMillis?.let { ceil(it / 100) / 10 } ?: "?"}s"
    }
    // The ability's green and red, §a and §c
    dashColor = if (dash == null) 0x55FF55 else 0xFF5555

    // To a tenth of a second like the dash
    fishStr = DrHud.agilityFishMillisLeft(now.toDouble())
      ?.takeIf { it < fishWarningMillis }
      ?.let { "${ceil(it / 100) / 10}s" }
  }

  private fun activeSecsLeft(now: Long): Int? {
    val (ability, castAt) = ownCast ?: return null
    val duration = durationFromAbility(ability) ?: return null
    val left = duration * 1000L - (now - castAt)
    return if (left > 0) ceil(left / 1000.0).toInt() else null
  }
}
