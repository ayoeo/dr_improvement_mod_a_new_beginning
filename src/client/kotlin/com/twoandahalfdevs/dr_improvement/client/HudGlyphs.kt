package com.twoandahalfdevs.dr_improvement.client

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import kotlin.math.abs
import kotlin.math.sign

// The glyphs DR's HUD is drawn with, found by their textures in the server pack's dungeonrealms:hud font so a pack
// update that renumbers them doesn't break reading or hiding them
class HudGlyphs(
  // Each ring glyph's fill, 0 to 1. The first frame is the empty track, drawn under the fill.
  val energyFill: Map<Int, Float>,
  val manaFill: Map<Int, Float>,
  // Every piece of a health bar: its track, health, overhealth and guard, in each colour. The party frames draw their
  // bars from them too.
  val healthBar: Set<Int>,
  // The pieces of a bar's track, which spans the whole bar, and of the guard drawn over it, as wide a share of the
  // bar as the guard is of max hp
  val barTrack: Set<Int>,
  val guard: Set<Int>,
  // The pieces of a bar's health, filling as wide a share of the track as hp is of max hp
  val healthFill: Set<Int>,
  // The frame of each slot DR draws beside the hotbar, and the icons for the dash and potions in them
  val slotFrame: Set<Int>,
  val dash: Set<Int>,
  val potion: Set<Int>,
  // The strips DR draws its panels, tracks and meters with: a pixel tall and as wide as the number in their texture's
  // name, until the pack's shader stretches them to the height their colour code gives
  val strip: Set<Int>,
  // The icons of the effects DR shows under the health bar
  val effect: Set<Int>,
  // The icons heading the hot zone and elite progress sections of the cards down the right of the screen
  val hotZoneIcon: Set<Int>,
  val eliteIcon: Set<Int>,
  // Each space glyph's advance
  private val spaces: Map<Int, Int>,
) {
  fun isRing(codePoint: Int): Boolean = codePoint in energyFill || codePoint in manaFill

  fun isSpace(codePoint: Int): Boolean = codePoint in spaces

  // Space glyphs that advance exactly this far, or null when the font's spaces can't make it up
  fun spacesFor(advance: Int): String? {
    val sign = advance.sign
    val choices = spaces.entries.filter { it.value.sign == sign }.sortedByDescending { abs(it.value) }
    var left = abs(advance)
    val text = StringBuilder()
    for ((codePoint, size) in choices) {
      while (left >= abs(size)) {
        text.appendCodePoint(codePoint)
        left -= abs(size)
      }
    }
    return if (left == 0) text.toString() else null
  }

  companion object {
    val EMPTY = HudGlyphs(
      emptyMap(), emptyMap(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet(),
      emptySet(), emptySet(), emptySet(), emptySet(), emptyMap(),
    )

    private const val RING_ENERGY = "dungeonrealms:hud/ring_energy.png"
    private const val RING_ENERGY_LOW = "dungeonrealms:hud/ring_energy_low.png"
    private const val RING_ENERGY_OUT = "dungeonrealms:hud/ring_energy_out.png"
    private const val RING_MANA = "dungeonrealms:hud/ring_mana.png"
    private const val HEALTH_BAR = "dungeonrealms:hud/top_bar_"
    // A piece of a bar's track, health, overhealth or guard, after the bar's style, like tall_green_yellow_2, which the
    // guard's pieces may leave out. The seam between health and guard isn't a piece of the guard's width.
    private val BAR_PIECE =
      Regex("""dungeonrealms:hud/top_bar_(?:\w+_)?(track|health|overhealth|guard)_(?:left|right|\d+)\.png""")
    private const val SLOT_FRAME = "minecraft:gui/sprites/hud/hotbar_offhand_left.png"
    private const val DASH = "dungeonrealms:hud/dash.png"
    private const val POTION = "dungeonrealms:hud/potion_health.png"
    private const val STRIP = "dungeonrealms:hud/strip_"
    private const val EFFECT = "dungeonrealms:hud/effect_"
    private const val HOT_ZONE_ICON = "dungeonrealms:hud/flame.png"
    private const val ELITE_ICON = "dungeonrealms:hud/skull.png"

    // The font's definitions from each pack that has one, lowest priority first, as the game merges them
    fun parse(fonts: List<JsonObject>): HudGlyphs {
      val energy = HashMap<Int, Float>()
      val mana = HashMap<Int, Float>()
      val healthBar = HashSet<Int>()
      val barTrack = HashSet<Int>()
      val guard = HashSet<Int>()
      val healthFill = HashSet<Int>()
      val slotFrame = HashSet<Int>()
      val dash = HashSet<Int>()
      val potion = HashSet<Int>()
      val strip = HashSet<Int>()
      val effect = HashSet<Int>()
      val hotZoneIcon = HashSet<Int>()
      val eliteIcon = HashSet<Int>()
      val spaces = HashMap<Int, Int>()

      for (font in fonts) {
        val providers = font.getAsJsonArray("providers") ?: continue
        for (element in providers) {
          val provider = element.asJsonObject
          when (provider.get("type")?.asString) {
            "space" -> provider.getAsJsonObject("advances")?.entrySet()?.forEach { (char, advance) ->
              val size = advance.asFloat
              if (size != 0f && size == size.toInt().toFloat()) {
                spaces[char.codePointAt(0)] = size.toInt()
              }
            }

            "bitmap" -> {
              val file = provider.get("file")?.asString ?: continue
              // Cells in reading order, the empty ones included so a ring's frames keep their index
              val cells = provider.getAsJsonArray("chars")?.flatMap { it.asString.codePoints().toArray().asList() }
                ?: continue
              when {
                file == RING_ENERGY || file == RING_ENERGY_LOW -> addRing(energy, cells)
                file == RING_ENERGY_OUT -> cells.filter(::isGlyph).forEach { energy[it] = 0f }
                file == RING_MANA -> addRing(mana, cells)
                file == SLOT_FRAME -> slotFrame += cells.filter(::isGlyph)
                file == DASH -> dash += cells.filter(::isGlyph)
                file == POTION -> potion += cells.filter(::isGlyph)
                file == HOT_ZONE_ICON -> hotZoneIcon += cells.filter(::isGlyph)
                file == ELITE_ICON -> eliteIcon += cells.filter(::isGlyph)
                file.startsWith(STRIP) -> strip += cells.filter(::isGlyph)
                file.startsWith(EFFECT) -> effect += cells.filter(::isGlyph)
                file.startsWith(HEALTH_BAR) -> {
                  val pieces = cells.filter(::isGlyph)
                  healthBar += pieces
                  when (BAR_PIECE.matchEntire(file)?.groupValues?.get(1)) {
                    "track" -> barTrack += pieces
                    "health" -> healthFill += pieces
                    "guard" -> guard += pieces
                  }
                }
              }
            }
          }
        }
      }

      return HudGlyphs(
        energy, mana, healthBar, barTrack, guard, healthFill, slotFrame, dash, potion, strip, effect, hotZoneIcon,
        eliteIcon, spaces,
      )
    }

    private fun addRing(fill: MutableMap<Int, Float>, frames: List<Int>) {
      val steps = frames.size - 1
      if (steps < 1) return
      frames.forEachIndexed { frame, codePoint ->
        if (isGlyph(codePoint)) fill[codePoint] = frame.toFloat() / steps
      }
    }

    // Bitmap fonts leave a cell empty with a null or a space
    private fun isGlyph(codePoint: Int) = codePoint != 0 && codePoint != ' '.code
  }
}

object HudFont : ResourceManagerReloadListener {
  private val ID = Identifier.fromNamespaceAndPath("dr_improvement_mod", "hud_font")
  private val FONT_FILE = Identifier.fromNamespaceAndPath("dungeonrealms", "font/hud.json")

  var glyphs = HudGlyphs.EMPTY
    private set

  fun init() {
    ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(ID, this)
  }

  override fun onResourceManagerReload(manager: ResourceManager) {
    glyphs = try {
      HudGlyphs.parse(manager.getResourceStack(FONT_FILE).map { resource ->
        resource.openAsReader().use { JsonParser.parseReader(it).asJsonObject }
      })
    } catch (e: Exception) {
      e.printStackTrace()
      HudGlyphs.EMPTY
    }
  }
}
