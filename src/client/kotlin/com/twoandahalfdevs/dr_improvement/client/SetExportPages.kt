package com.twoandahalfdevs.dr_improvement.client

// Reading DR's Profile (its stats tabs and Trinkets), the skill tree and the guild village upgrades, as plain text.
// DR draws these as dialogs: a body of glyph art where each button and stat is a stretch of text with something to show
// on hover and, for buttons, something to send back on click. The Minecraft side (SetExport) turns a dialog into a
// DialogView, and the Trinket Box's menu slots into MenuItems.

// A menu slot's item, or an item a dialog shows on hover, as plain text: its name and lore lines
data class MenuItem(val id: String, val name: String, val lore: List<String>)

// A stretch of a dialog's body that shows the same thing on hover and does the same thing on click
data class DialogPart(
  // What it draws: glyph art (private use characters) and labels
  val text: String,
  // The hover text, plain, with its line breaks. DR wraps it at about 40 characters.
  val hover: String? = null,
  // The colour the hover text starts in, like "dark_green"
  val hoverColor: String? = null,
  // An item shown on hover instead
  val hoverItem: MenuItem? = null,
  // What clicking sends back: DR's dr_click payload, like "5180:11"
  val click: String? = null,
)

data class DialogView(val title: String, val parts: List<DialogPart>)

// The Profile's stats tabs, by the name on their hover. The Crossbow tab shows the off hand's bolts, so it's exported as
// the off hand's offensive stats.
enum class StatTab(val tabName: String, val label: String, val hand: String, val category: String) {
  OFFENSIVE("Offensive stats", "Offensive", "main_hand", "offensive"),
  CROSSBOW("Crossbow", "Crossbow", "off_hand", "offensive"),
  DEFENSIVE("Defensive stats", "Defensive", "main_hand", "defensive"),
  UTILITY("Utility stats", "Utility", "main_hand", "utility"),
  MAGIC("Magic stats", "Magic", "main_hand", "magic"),
  PROFESSION("Profession stats", "Profession", "main_hand", "profession"),
  ATTRIBUTE("Attribute stats", "Attribute", "main_hand", "attribute");

  companion object {
    fun ofTabName(name: String) = entries.firstOrNull { it.tabName == name }
  }
}

// One contribution to a stat, as its hover lists it: "Treacherous Ring: +8", "Faith: +5%",
// "Guild Village Weaponsmith: +5 - 5". min and max are equal unless the source gives a range.
data class StatSource(val name: String, val min: Double, val max: Double, val percent: Boolean)

// A stat as its hover shows it. [shown] is the headline value ("18% (cap 25%)"), which the game rounds; the sources hold
// the exact amounts. [notes] are other lines among the sources, like an attribute's "+7.5% Axe DMG".
data class StatEntry(
  val stat: String,
  val shown: String,
  val cap: Double?,
  val sources: List<StatSource>,
  val notes: List<String>,
)

// [state] is the colour the node's name is in: dark_green when maxed, yellow when it can take points, and so on
data class SkillNode(val name: String, val level: Int, val maxLevel: Int, val current: String?, val value: Double?, val state: String)

// An active or skill modifier. [state] is the colour its name is in.
data class SkillAbility(val name: String, val state: String?, val picked: Boolean)

data class SkillTree(
  val className: String,
  val pointsSpent: Int?,
  val bonusHealth: Double?,
  val nodes: List<SkillNode>,
  val abilities: List<SkillAbility>,
)

data class GuildUpgrade(val value: Double, val level: Int?, val maxLevel: Int?)

object SetExportPages {
  // Every stat the Profile is known to show, so anything else is reported instead of exported
  val KNOWN_STATS = setOf(
    "Melee Damage", "Range Damage", "Vs Monsters", "Vs Players", "Vs Elites", "Accuracy", "Critical Hit",
    "Critical Damage", "Crushing", "Shatter", "Execute", "Cleave", "Piercing", "Ice Damage", "Fire Damage",
    "Poison Damage", "Pure Damage", "Lightning Damage", "Void Damage", "Dps", "Impale", "Multishot", "Slow", "Chain",
    "Damage Dealt", "Damage Taken",
    "Health Points", "Armor", "Damage Reduction", "Block", "Dodge", "Reflection", "Thorns", "Elemental Resistance",
    "Healing",
    "Life Steal", "Hps", "Energy Regen", "Key Find", "Item Find", "Gem Find", "Energy Recovery", "Energy Drain",
    "Movement Speed", "Hp Recovery", "Feather Falling", "Passive Movement Speed",
    "Mana Regen", "Mana Recovery", "Cooldown Recovery", "Max Mana",
    "Strength", "Dexterity", "Vitality", "Intellect",
  )

  val CLASSES = listOf("Paladin", "Warrior", "Rogue", "Reaver")

  // Every levelled skill tree node, by class. The build calculator models each of these (or knows it has no effect on
  // a fight), so a node missing here gets reported.
  val KNOWN_NODES: Map<String, Set<String>> = mapOf(
    "Paladin" to setOf(
      "Purity", "Strength in Numbers", "Holy Wrath", "Mace Mastery", "Defender", "Cleansing Aura", "Sanctified",
      "Bastion", "Smite", "Exorcism", "Attunement", "Guardian Angel", "Faith", "Holy Strikes", "Crushing Blows",
      "Quick Recovery", "Devotion Aura", "Holy Blessing", "Zeal Aura", "Sanctity",
    ),
    "Warrior" to setOf(
      "Tough Skin", "Weathered Warrior", "Relentless Pursuit", "Rage", "Madman", "Axe Mastery", "Shake It Off",
      "Unstoppable Force", "Shield Wall", "Sustainability", "Devour", "Frenzy", "Immovable Object",
      "Overwhelming Odds", "Fiery Fury", "Gladiator", "Vampyric", "Blood Drinker", "Shattering Steel", "Juggernaut",
      "Champion",
    ),
    "Reaver" to setOf(
      "Arcane Literacy", "Blood Transfusion", "Desecration", "Scythe Mastery", "Numb", "Arcane Obscurity",
      "Slicing Blows", "Putrid Proliferation", "Phylactery", "Cull The Weak", "Leech", "Mirrored Warding", "Undying",
      "Blood Rites", "Deathly Chill", "Death Rites", "Sapping", "Mortal Transmutation", "Soul Harvest",
      "Necrotic Invigoration", "Draining",
    ),
    "Rogue" to setOf(
      "Analysis", "Ambush", "Adrenaline", "Sword Mastery", "Vicious", "It's Just My Nature", "Precision", "Swift",
      "Greedy", "Grave Robber", "Underdog", "Shadowmeld", "Scoundrel", "Recuperation", "Toxic Steel", "Potency",
      "Adroitness", "Band of Thieves", "Leeching Poison", "Feather Falling", "First Strike",
    ),
  )

  // A skill's name is in this colour once it's fully unlocked: a maxed node, or a picked active or modifier
  const val UNLOCKED_COLOR = "dark_green"

  private val ATTRIBUTES = setOf("Strength", "Dexterity", "Vitality", "Intellect")
  private val GUILD_SOURCES = setOf("Guild Village Weaponsmith", "Guild Village Armorsmith")
  private val CONSUMABLES = setOf("Bakery Buff", "Fish Buff")

  private const val NUMBER = """[+-]?\d[\d,]*(?:\.\d+)?"""

  // Greedy on the name, since a name can hold ": " itself ("Artifact: Smite")
  private val sourceRegex = Regex("""^(.+): ($NUMBER)(%?)(?: - ($NUMBER)(%?))?$""")
  private val rangeTailRegex = Regex("""^- $NUMBER%?$""")
  private val headlineRegex = Regex("""^([^:]+): (.+)$""")
  private val capRegex = Regex("""\(cap ($NUMBER)%\)""")
  private val nodeRegex = Regex("""^(.+) (\d+)/(\d+)$""")
  private val classTabRegex = Regex("""^The (\w+)$""")
  private val pointsSpentRegex = Regex("""(\d+) points? spent here""")
  private val trinketPickRegex = Regex("""Pick an? (\w+) from your""")
  private val bonusHealthRegex = Regex("""Bonus health\s*(?:($NUMBER)|None)""")
  private val firstNumber = Regex(NUMBER)

  private fun number(text: String) = text.replace(",", "").toDouble()

  private fun firstLine(text: String) = text.substringBefore('\n')

  // The title's last step: "Profile > Skill Tree" is the Skill Tree
  private fun screenName(view: DialogView) = view.title.substringAfterLast(" > ")

  // What a dialog's text says, without its glyph art. Labels with nothing to hover run together in one part.
  private fun visible(text: String) = text.filterNot { it in '\uE000'..'\uF8FF' }

  fun parseSource(line: String): StatSource? {
    val m = sourceRegex.matchEntire(line.trim()) ?: return null
    val min = number(m.groupValues[2])
    val max = m.groupValues[4].takeIf { it.isNotEmpty() }?.let(::number) ?: min
    val percent = m.groupValues[3] == "%" || m.groupValues[5] == "%"
    return StatSource(m.groupValues[1], min, max, percent)
  }

  // A stat's hover: "Critical Hit: 25%", its description, a blank line, then one line per source. Attributes put what
  // they grant in a block of its own before the sources ("+7.5% Axe DMG").
  fun parseStat(hover: String): StatEntry? {
    val lines = hover.lines()
    val m = headlineRegex.matchEntire(lines.first().trim()) ?: return null
    val blank = lines.indexOfFirst { it.isBlank() }
    if (blank < 0) return null
    val sources = mutableListOf<StatSource>()
    val notes = mutableListOf<String>()
    var block = mutableListOf<String>()
    for (line in lines.drop(blank + 1) + "") {
      if (line.isNotBlank()) {
        block.add(line.trim())
        continue
      }
      readSources(block, sources, notes)
      block = mutableListOf()
    }
    val shown = m.groupValues[2].trim()
    val cap = capRegex.find(shown)?.groupValues?.get(1)?.let(::number)
    return StatEntry(m.groupValues[1].trim(), shown, cap, sources, notes)
  }

  // The hover wraps a long source over lines at any space: "[+6] Reflective Royal Platemail Leggings of" / "Thorns:
  // +6100", "...Boots: +17 -" / "19", even "...Boots: +13" / "- 15". So lines are joined until they read as a source.
  private fun readSources(block: List<String>, sources: MutableList<StatSource>, notes: MutableList<String>) {
    val pending = mutableListOf<String>()
    var i = 0
    while (i < block.size) {
      pending.add(block[i])
      val joined = pending.joinToString(" ")
      val source = parseSource(joined)
      if (source != null) {
        val next = block.getOrNull(i + 1)
        val ranged = next?.takeIf { rangeTailRegex.matches(it) }?.let { parseSource("$joined $it") }
        if (ranged != null) i++
        sources.add(ranged ?: source)
        pending.clear()
      }
      i++
    }
    notes.addAll(pending)
  }

  // ---------------------------------------------------------------- the Profile

  // Your own Profile, not another player's ("Someone's Profile")
  fun isOwnProfile(view: DialogView) = view.title == "Profile"

  // The stats tabs, by what clicking each sends back
  fun profileTabs(view: DialogView): Map<String, StatTab> = buildMap {
    for (part in view.parts) {
      val click = part.click ?: continue
      val tab = part.hover?.let { StatTab.ofTabName(firstLine(it)) } ?: continue
      put(click, tab)
    }
  }

  // The stats the Profile shows for its current tab: each stat's hover lists where it comes from
  fun parseProfileStats(view: DialogView): List<StatEntry> =
    view.parts.mapNotNull { it.hover }.distinct().mapNotNull(::parseStat)

  // ---------------------------------------------------------------- the skill tree

  // The skill tree of your own class. Each class has a tab whose hover says how many points it has ("The Rogue",
  // "100 points spent here.", "Your class."); every tab is clickable but the one on show. Null for another class's
  // tree, or any other dialog.
  fun parseOwnSkillTree(view: DialogView): SkillTree? {
    if (screenName(view) != "Skill Tree") return null
    val tabs = linkedMapOf<String, String>()
    val clickable = mutableSetOf<String>()
    for (part in view.parts) {
      val hover = part.hover ?: continue
      val lines = hover.lines()
      if (lines.size < 2 || !lines[1].contains("spent here")) continue
      val className = classTabRegex.matchEntire(lines[0])?.groupValues?.get(1) ?: continue
      tabs[className] = hover
      if (part.click != null) clickable.add(className)
    }
    val shown = (tabs.keys - clickable).singleOrNull() ?: return null
    val tab = tabs.getValue(shown)
    if (!tab.contains("Your class")) return null

    val nodes = linkedMapOf<String, SkillNode>()
    val abilities = linkedMapOf<String, SkillAbility>()
    for (part in view.parts) {
      val hover = part.hover ?: continue
      val name = firstLine(hover)
      if (name.startsWith("Active: ") || name.startsWith("Skill Modifier: ")) {
        abilities.getOrPut(name) { SkillAbility(name, part.hoverColor, part.hoverColor == UNLOCKED_COLOR) }
        continue
      }
      val m = nodeRegex.matchEntire(name) ?: continue
      val nodeName = m.groupValues[1]
      if (nodeName in nodes) continue
      val current = hover.lines().firstOrNull { it.startsWith("Current: ") }?.removePrefix("Current: ")?.trim()
      val value = current?.let { firstNumber.find(it)?.value?.let(::number) }
      nodes[nodeName] = SkillNode(nodeName, m.groupValues[2].toInt(), m.groupValues[3].toInt(), current, value, part.hoverColor ?: "")
    }
    if (nodes.isEmpty()) return null

    val pointsSpent = pointsSpentRegex.find(tab)?.groupValues?.get(1)?.toInt() ?: 0
    return SkillTree(shown, pointsSpent, bonusHealth(view), nodes.values.toList(), abilities.values.toList())
  }

  // The class panel's "Bonus health" with "+3000" (or "None") after it. A picked skill's details take the panel's
  // place, and then it isn't there.
  private fun bonusHealth(view: DialogView): Double? {
    val m = bonusHealthRegex.find(view.parts.joinToString("") { visible(it.text) }) ?: return null
    return m.groupValues[1].takeIf { it.isNotEmpty() }?.let(::number) ?: 0.0
  }

  // ---------------------------------------------------------------- trinkets

  // The Profile's Trinkets: each slot shows its trinket on hover, then a Change button ("Pick a ring from your
  // inventory, or unequip this one."), or an Equip button when it's empty. Empty slots are left out, so nothing
  // equipped gives an empty map; null means this isn't the Trinkets dialog.
  fun parseTrinketsDialog(view: DialogView): Map<String, MenuItem>? {
    if (screenName(view) != "Trinkets") return null
    val trinkets = linkedMapOf<String, MenuItem>()
    val slots = mutableSetOf<String>()
    var shown: MenuItem? = null
    for (part in view.parts) {
      if (part.hoverItem != null) {
        shown = part.hoverItem
        continue
      }
      val hover = part.hover ?: continue
      val action = firstLine(hover)
      if (action != "Change" && action != "Equip") continue
      val slot = trinketPickRegex.find(hover.replace('\n', ' '))?.groupValues?.get(1)?.lowercase() ?: continue
      slots.add(slot)
      val item = shown
      if (action == "Change" && item != null && slot !in trinkets) trinkets[slot] = item
      shown = null
    }
    return if (slots.isNotEmpty()) trinkets else null
  }

  private val trinketSlotRegex = Regex("""^Pickup-Click: Remove (\w+)$""")

  // The Trinket Box menu: what's in each of its slots (ring, amulet, glove, lure, relic), as parseTrinketsDialog
  fun parseTrinketBox(title: String, slots: Map<Int, MenuItem>): Map<String, MenuItem>? {
    if (title != "Trinket Box") return null
    val trinkets = linkedMapOf<String, MenuItem>()
    var slotsSeen = 0
    for ((_, item) in slots.toSortedMap()) {
      val type = item.lore.firstNotNullOfOrNull { trinketSlotRegex.matchEntire(it.trim())?.groupValues?.get(1) } ?: continue
      slotsSeen++
      if (!item.name.startsWith("Empty ")) trinkets[type.lowercase()] = item
    }
    return if (slotsSeen > 0) trinkets else null
  }

  // ---------------------------------------------------------------- the guild village

  private val upgradeValueRegex = Regex("""Now ($NUMBER)""")

  // A guild village building's Upgrades tab. Each upgrade's icon shows its name on hover, and the text beside it reads
  // "Reduced Energy Cost  Level 5/5", with "Now 5%" on the line under. Empty for the building's other tab.
  fun parseGuildUpgrades(view: DialogView): Map<String, GuildUpgrade> {
    val text = view.parts.joinToString("") { visible(it.text) }
    val rows = view.parts.mapNotNull { it.hover }.filter { '\n' !in it }.distinct()
      .mapNotNull { name -> Regex("""${Regex.escape(name)}\s+Level (\d+)/(\d+)""").find(text)?.let { name to it } }
      .sortedBy { (_, heading) -> heading.range.first }
    return buildMap {
      for ((i, row) in rows.withIndex()) {
        val (name, heading) = row
        // "Max level" sits before or after the value, depending on the column it lands in
        val end = rows.getOrNull(i + 1)?.second?.range?.first ?: text.length
        val value = upgradeValueRegex.find(text.substring(heading.range.last + 1, end))?.groupValues?.get(1) ?: continue
        put(name, GuildUpgrade(number(value), heading.groupValues[1].toInt(), heading.groupValues[2].toInt()))
      }
    }
  }

  // ---------------------------------------------------------------- sources

  // Where a stat's contribution comes from. Gear is matched against what's worn and held; trinkets aren't visible
  // outside their own screen, so they go by DR's naming.
  enum class SourceKind(val key: String) {
    BASE("base"),
    CLASS_BASE("class_base"),
    ATTRIBUTE("attribute"),
    GUILD("guild"),
    CONSUMABLE("consumable"),
    GEAR("gear"),

    // A ring, amulet, glove, lure or relic, with which of those it is as its slot
    TRINKET("trinket"),
    SKILL("skill"),

    // A node from another class's tree, like a nearby Paladin's Devotion Aura
    ALLY_AURA("ally_aura"),

    // Another stat feeding this one, like Passive Movement Speed in Movement Speed
    DERIVED("derived"),
  }

  data class Classified(val kind: SourceKind, val slot: String? = null)

  // [gearSlots] and [trinketSlots] map what's worn to its slot. [ownNodes] are the nodes you have points in; a known node
  // you don't have is someone else's aura reaching you.
  fun classify(name: String, gearSlots: Map<String, String>, trinketSlots: Map<String, String>, ownNodes: Set<String>): Classified? {
    gearSlots[name]?.let { return Classified(SourceKind.GEAR, it) }
    trinketSlots[name]?.let { return Classified(SourceKind.TRINKET, it) }
    return when {
      name == "Base Value" -> Classified(SourceKind.BASE)
      name.endsWith(" Base Stats") && name.removeSuffix(" Base Stats") in CLASSES -> Classified(SourceKind.CLASS_BASE)
      name in ATTRIBUTES -> Classified(SourceKind.ATTRIBUTE)
      name in GUILD_SOURCES -> Classified(SourceKind.GUILD)
      name in CONSUMABLES -> Classified(SourceKind.CONSUMABLE)
      name in ownNodes -> Classified(SourceKind.SKILL)
      name in KNOWN_STATS -> Classified(SourceKind.DERIVED)
      KNOWN_NODES.values.any { name in it } -> Classified(SourceKind.ALLY_AURA)
      // Going by DR's naming, for a trinket its screen didn't show
      name.endsWith(" Ring") || name.startsWith("Ring of ") -> Classified(SourceKind.TRINKET, "ring")
      name.startsWith("Amulet of ") -> Classified(SourceKind.TRINKET, "amulet")
      else -> null
    }
  }
}
