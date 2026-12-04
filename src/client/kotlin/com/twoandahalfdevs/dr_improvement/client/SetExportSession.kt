package com.twoandahalfdevs.dr_improvement.client

import com.google.gson.FieldNamingPolicy
import com.google.gson.Gson
import com.google.gson.GsonBuilder

// What /exportset has captured so far, what's still needed, and the export file's contents. Kept free of Minecraft
// types so it can be tested on its own.

class CapturedTab(val stats: List<StatEntry>, val gear: String)

class ExportSession(var hasCrossbow: Boolean) {
  val tabs = linkedMapOf<StatTab, CapturedTab>()
  var tree: SkillTree? = null

  // Slot (ring, amulet, ...) to what's in it. Purity and Leeching Poison move a ring's element damage onto their own
  // line, so without the trinkets such a ring wouldn't show up anywhere.
  var trinkets: Map<String, MenuItem>? = null

  // Viewing a tab again replaces it. Tabs captured with different gear worn no longer describe the set, so they're
  // dropped; returns true when that happened.
  fun recordTab(tab: StatTab, stats: List<StatEntry>, gear: String): Boolean {
    val stale = tabs.filterValues { it.gear != gear }.keys
    stale.forEach(tabs::remove)
    tabs[tab] = CapturedTab(stats, gear)
    return stale.isNotEmpty()
  }

  // Profession stats don't matter in a fight. The Crossbow tab counts when the Profile has one.
  fun requiredTabs(): List<StatTab> =
    listOf(StatTab.OFFENSIVE, StatTab.DEFENSIVE, StatTab.UTILITY, StatTab.MAGIC, StatTab.ATTRIBUTE) +
      (if (hasCrossbow) listOf(StatTab.CROSSBOW) else emptyList())

  fun missing(): List<String> {
    val stats = requiredTabs().filter { it !in tabs }.map { "the ${it.label} stats tab" }
    return stats +
      (if (tree == null) listOf("your class's skill tree") else emptyList()) +
      (if (trinkets == null) listOf("your Trinkets") else emptyList())
  }

  val complete get() = missing().isEmpty()
}

// ---------------------------------------------------------------- the export file

data class ExportItem(
  val name: String,
  val itemId: String,
  // sword, axe, mace, scythe or crossbow, from the item; null for armour
  val kind: String?,
  val type: String?,
  val tier: Int?,
  val rarity: String?,
  val enchantLevel: Int?,
  val augmentations: Map<String, Int>,
  val imprints: Map<String, Int>,
  val lore: List<String>,
)

data class ExportTrinket(val name: String, val lore: List<String>)

data class ExportSource(val name: String, val kind: String, val slot: String?, val min: Double, val max: Double, val percent: Boolean)

data class ExportStat(val stat: String, val shown: String, val cap: Double?, val sources: List<ExportSource>, val notes: List<String>)

data class ExportNode(val name: String, val level: Int, val maxLevel: Int, val current: String?, val value: Double?, val state: String)

// [picked]: an active you've unlocked, or a modifier you've picked
data class ExportAbility(val name: String, val state: String?, val picked: Boolean)

data class ExportTree(
  val className: String,
  val pointsSpent: Int?,
  val bonusHealth: Double?,
  val nodes: List<ExportNode>,
  val abilities: List<ExportAbility>,
)

// A guild village building's upgrades as you last saw them, since Reduced Energy Cost shows nowhere else
data class ExportGuildBuilding(val seenAt: String, val upgrades: Map<String, GuildUpgrade>)

// Something left out of the export because the calculator doesn't know it
data class ExportIgnored(val what: String, val name: String, val where: String)

data class SetExportDoc(
  val format: String,
  val version: Int,
  val exportedAt: String,
  val player: String,
  val skillTree: ExportTree,
  val equipment: Map<String, ExportItem>,
  // ring, amulet, glove, lure, relic: whichever are filled
  val trinkets: Map<String, ExportTrinket>,
  // "main_hand" / "off_hand" to category ("offensive", ...) to its stats. The off hand has the Crossbow tab, as its
  // offensive stats.
  val hands: Map<String, Map<String, List<ExportStat>>>,
  // "Weaponsmith" / "Armorsmith"; empty until you've viewed their Upgrades with the mod running
  val guildVillage: Map<String, ExportGuildBuilding>,
  val ignored: List<ExportIgnored>,
)

object SetExportBuilder {
  const val FORMAT = "dr_improvement_mod.set_export"
  const val VERSION = 1

  // The build calculator reads these files, so their field names are snake_case and every field is written
  val gson: Gson = GsonBuilder()
    .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
    .setPrettyPrinting()
    .disableHtmlEscaping()
    .serializeNulls()
    .create()

  fun toJson(doc: SetExportDoc): String = gson.toJson(doc)

  // [equipment] is keyed by slot (helmet, chestplate, leggings, boots, weapon, offhand). Unknown stats, sources and
  // skill nodes are left out and listed in [SetExportDoc.ignored] for the caller to report.
  fun build(
    session: ExportSession,
    player: String,
    exportedAt: String,
    equipment: Map<String, ExportItem>,
    guildVillage: Map<String, ExportGuildBuilding>,
  ): SetExportDoc {
    val tree = requireNotNull(session.tree) { "The skill tree hasn't been captured" }
    val ignored = mutableListOf<ExportIgnored>()

    val known = SetExportPages.KNOWN_NODES[tree.className].orEmpty()
    if (tree.className !in SetExportPages.CLASSES) {
      ignored.add(ExportIgnored("class", tree.className, "skill tree"))
    }
    val nodes = tree.nodes.filter { node ->
      (node.name in known).also { if (!it) ignored.add(ExportIgnored("skill node", node.name, "${tree.className} tree")) }
    }
    val ownNodes = nodes.filter { it.level > 0 }.map { it.name }.toSet()
    val gearSlots = equipment.entries.associate { (slot, item) -> item.name to slot }
    val trinkets = session.trinkets.orEmpty()
    val trinketSlots = trinkets.entries.associate { (slot, item) -> item.name to slot }

    val hands = linkedMapOf<String, MutableMap<String, MutableList<ExportStat>>>()
    for ((tab, captured) in session.tabs.entries.sortedBy { it.key }) {
      val where = "${tab.label} stats"
      val stats = hands.getOrPut(tab.hand) { linkedMapOf() }.getOrPut(tab.category) { mutableListOf() }
      for (entry in captured.stats) {
        if (entry.stat !in SetExportPages.KNOWN_STATS) {
          ignored.add(ExportIgnored("stat", entry.stat, where))
          continue
        }
        val sources = entry.sources.mapNotNull { source ->
          val c = SetExportPages.classify(source.name, gearSlots, trinketSlots, ownNodes)
          if (c == null) {
            ignored.add(ExportIgnored("source", source.name, "${entry.stat}, $where"))
            null
          } else {
            ExportSource(source.name, c.kind.key, c.slot, source.min, source.max, source.percent)
          }
        }
        stats.add(ExportStat(entry.stat, entry.shown, entry.cap, sources, entry.notes))
      }
    }

    return SetExportDoc(
      format = FORMAT,
      version = VERSION,
      exportedAt = exportedAt,
      player = player,
      skillTree = ExportTree(
        tree.className, tree.pointsSpent, tree.bonusHealth,
        nodes.map { ExportNode(it.name, it.level, it.maxLevel, it.current, it.value, it.state) },
        tree.abilities.map { ExportAbility(it.name, it.state, it.picked) },
      ),
      equipment = equipment,
      trinkets = trinkets.mapValues { (_, item) -> ExportTrinket(item.name, item.lore) },
      hands = hands,
      guildVillage = guildVillage,
      ignored = ignored.distinct(),
    )
  }
}
