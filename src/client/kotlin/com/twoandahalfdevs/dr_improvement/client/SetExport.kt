package com.twoandahalfdevs.dr_improvement.client

import com.google.gson.reflect.TypeToken
import com.twoandahalfdevs.dr_improvement.mixin.DialogScreenAccessor
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.dialog.DialogScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket
import net.minecraft.server.dialog.Dialog
import net.minecraft.server.dialog.body.PlainMessage
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Optional

// /exportset: walks you through the screens that hold your set's stats, captures them as you go, and writes them out
// for the build calculator once everything's been seen. Just a convenience feature for vee.
//
// DR draws the Profile and skill tree as dialogs. The Profile shows one stats tab at a time and nothing in it says
// which (only its glyph art), so a stats view is identified by the tab button clicked to open it.
object SetExport {
  // A click on a tab shows it in the next dialog, normally within a few ticks
  private const val TAB_OPEN_WITHIN_MILLIS = 5000L
  private const val DR_DIALOG = "dr:dialog"

  private var session: ExportSession? = null

  // The dialog last read, so each one is read once
  private var lastDialog: Dialog? = null
  private var profileTabs: Map<String, StatTab> = emptyMap()
  private var pendingTab: StatTab? = null
  private var pendingAt = 0L

  private var filledContainerId = -1
  private var filledTitle = ""
  private var mostFilled = 0

  fun init() {
    ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
      dispatcher.register(
        ClientCommands.literal("exportset")
          .executes { start(); 1 }
          .then(ClientCommands.literal("cancel").executes { cancel(); 1 })
      )
    }
  }

  private fun start() {
    val player = Minecraft.getInstance().player ?: return
    session = ExportSession(hasCrossbow = player.offhandItem.`is`(Items.CROSSBOW))
    pendingTab = null
    say("Started. Open your Profile, then:", ChatFormatting.YELLOW)
    say("1. Click each stats tab: Offensive, Defensive, Utility, Magic and Attribute, and Crossbow if it's there.")
    say("2. Open the Skill Tree, showing your own class's tree.")
    say("3. Open Trinkets.")
    say("It saves by itself once all of these have been seen. /exportset cancel stops it.")
  }

  private fun cancel() {
    if (session == null) {
      say("Nothing to cancel.")
      return
    }
    session = null
    say("Cancelled. Nothing was saved.")
  }

  @JvmStatic
  fun onPacketSent(packet: Packet<*>) {
    if (session == null || packet !is ServerboundCustomClickActionPacket) return
    if (packet.id().toString() != DR_DIALOG) return
    val tab = profileTabs[drClick(packet.payload()) ?: return] ?: return
    // Profession stats don't matter in a fight
    if (tab == StatTab.PROFESSION) return
    pendingTab = tab
    pendingAt = System.currentTimeMillis()
  }

  fun tick(mc: Minecraft) {
    when (val screen = mc.gui.screen()) {
      is DialogScreen<*> -> onDialog(mc, (screen as DialogScreenAccessor).dialog())
      is AbstractContainerScreen<*> -> onMenu(mc, screen)
      null -> {
        // Closing the Profile ends whatever it was part of
        lastDialog = null
        pendingTab = null
      }
      else -> {}
    }
  }

  private fun onDialog(mc: Minecraft, dialog: Dialog) {
    if (dialog === lastDialog) return
    lastDialog = dialog
    val title = dialog.common().title().string
    if (session == null && !GuildVillageMemory.watches(title)) return
    val view = dialogView(dialog)
    GuildVillageMemory.observe(view)

    val s = session ?: return
    val player = mc.player ?: return
    val tab = pendingTab?.takeIf { System.currentTimeMillis() - pendingAt <= TAB_OPEN_WITHIN_MILLIS }
    pendingTab = null
    if (SetExportPages.isOwnProfile(view)) {
      profileTabs = SetExportPages.profileTabs(view)
      if (profileTabs.isNotEmpty()) s.hasCrossbow = StatTab.CROSSBOW in profileTabs.values
      if (tab != null) captureTab(s, player, tab, SetExportPages.parseProfileStats(view))
      return
    }
    SetExportPages.parseOwnSkillTree(view)?.let { captureTree(s, it) }
    SetExportPages.parseTrinketsDialog(view)?.let { captureTrinkets(s, it) }
  }

  private fun onMenu(mc: Minecraft, screen: AbstractContainerScreen<*>) {
    lastDialog = null
    val menu = screen.menu
    val title = screen.title.string
    val slots = containerItems(menu)

    // Leaving a menu, DR empties it a slot at a time before the next one opens. Those part-empty states would replace
    // what was read from the full menu, so nothing is read from a menu once it starts emptying.
    if (menu.containerId != filledContainerId || title != filledTitle) {
      filledContainerId = menu.containerId
      filledTitle = title
      mostFilled = 0
    }
    if (slots.size < mostFilled) return
    mostFilled = slots.size

    val s = session ?: return
    if (mc.player == null) return
    SetExportPages.parseTrinketBox(title, slots)?.let { captureTrinkets(s, it) }
  }

  private fun captureTab(s: ExportSession, player: Player, tab: StatTab, stats: List<StatEntry>) {
    val firstTime = tab !in s.tabs
    if (!firstTime && s.tabs.getValue(tab).stats == stats) return
    if (s.recordTab(tab, stats, gearFingerprint(player))) {
      say("Your gear changed, so the stats tabs seen before it did were cleared. View them again.", ChatFormatting.RED)
    }
    if (firstTime) say("Got the ${tab.label} stats (${stats.size}).", ChatFormatting.GREEN)
    afterCapture(s, player, firstTime)
  }

  private fun captureTree(s: ExportSession, tree: SkillTree) {
    if (s.tree == tree) return
    val firstTime = s.tree == null
    s.tree = tree
    if (firstTime) say("Got the ${tree.className} skill tree.", ChatFormatting.GREEN)
    Minecraft.getInstance().player?.let { afterCapture(s, it, firstTime) }
  }

  private fun captureTrinkets(s: ExportSession, trinkets: Map<String, MenuItem>) {
    if (s.trinkets == trinkets) return
    val firstTime = s.trinkets == null
    s.trinkets = trinkets
    if (firstTime) say("Got your trinkets.", ChatFormatting.GREEN)
    Minecraft.getInstance().player?.let { afterCapture(s, it, firstTime) }
  }

  private fun afterCapture(s: ExportSession, player: Player, announce: Boolean) {
    val missing = s.missing()
    if (missing.isNotEmpty()) {
      if (announce) say("Still to view: ${missing.joinToString(", ")}.")
      return
    }
    session = null
    finish(s, player)
  }

  private fun finish(s: ExportSession, player: Player) {
    val now = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
    val doc = SetExportBuilder.build(
      s,
      player.name.string,
      now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
      equipment(player, s),
      GuildVillageMemory.buildings(),
    )
    for (ignored in doc.ignored) {
      say("Unknown ${ignored.what} \"${ignored.name}\" (${ignored.where}). It was left out; add it to the calculator's model.", ChatFormatting.RED)
    }
    if (doc.guildVillage["Weaponsmith"] == null) {
      say("Reduced Energy Cost is only shown in the guild village Weaponsmith. Open its Upgrades once with the mod running so exports include it.", ChatFormatting.GOLD)
    }

    val folder = exportFolder()
    val stamp = now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    val file = folder.resolve(safeFileName("${doc.player}-${doc.skillTree.className}-$stamp") + ".json")
    try {
      Files.createDirectories(folder)
      val tmp = folder.resolve(file.fileName.toString() + ".tmp")
      Files.writeString(tmp, SetExportBuilder.toJson(doc))
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      say("Saved your set to $file", ChatFormatting.GREEN)
    } catch (e: Exception) {
      say("Couldn't save to $file: ${e.message}", ChatFormatting.RED)
    }
  }

  private fun exportFolder(): Path {
    val configured = ModConfig.settings.exportFolder.trim()
    return if (configured.isNotEmpty()) Path.of(configured)
    else FabricLoader.getInstance().gameDir.resolve("dr_improvement_mod").resolve("exports")
  }

  private fun safeFileName(name: String) = name.replace(Regex("""[^A-Za-z0-9._-]+"""), "_")

  private fun say(text: String, colour: ChatFormatting = ChatFormatting.GRAY) {
    Minecraft.getInstance().player?.sendSystemMessage(
      Component.literal("[Set Export] ").withStyle(ChatFormatting.GOLD).append(Component.literal(text).withStyle(colour))
    )
  }

  // ---------------------------------------------------------------- dialogs

  // The dialog's body as parts: runs of text with the same hover and click. A body is thousands of glyphs sharing a
  // few dozen hovers (each glyph with its own copy), so each different hover is turned into text once.
  private fun dialogView(dialog: Dialog): DialogView {
    class Run(val part: DialogPart, val hover: HoverEvent?, val text: StringBuilder)

    val runs = mutableListOf<Run>()
    val hovers = HashMap<HoverEvent, DialogPart>()
    for (body in dialog.common().body()) {
      val contents = (body as? PlainMessage)?.contents() ?: continue
      contents.visit(FormattedText.StyledContentConsumer<Unit> { style, text ->
        val hover = style.hoverEvent
        val click = (style.clickEvent as? ClickEvent.Custom)?.takeIf { it.id().toString() == DR_DIALOG }?.let { drClick(it.payload()) }
        val last = runs.lastOrNull()
        if (last != null && last.hover == hover && last.part.click == click) {
          last.text.append(text)
        } else {
          val described = hover?.let { hovers.getOrPut(it) { describeHover(it) } } ?: DialogPart("")
          runs.add(Run(described.copy(click = click), hover, StringBuilder(text)))
        }
        Optional.empty()
      }, Style.EMPTY)
    }
    return DialogView(dialog.common().title().string, runs.map { it.part.copy(text = it.text.toString()) })
  }

  private fun describeHover(hover: HoverEvent): DialogPart = when (hover) {
    is HoverEvent.ShowText -> DialogPart("", hover = hover.value().string, hoverColor = firstColor(hover.value()))
    is HoverEvent.ShowItem -> DialogPart("", hoverItem = menuItem(hover.item().create()))
    else -> DialogPart("")
  }

  // The colour of a text's first visible characters: "dark_green", or "#A0A0A0" for one without a name
  private fun firstColor(text: Component): String? =
    text.visit(FormattedText.StyledContentConsumer { style, piece ->
      if (piece.isBlank()) Optional.empty() else Optional.of(style.color?.serialize() ?: "")
    }, Style.EMPTY).orElse("").ifEmpty { null }

  // DR's buttons send back {dr_click: "<dialog>:<button>"}
  private fun drClick(payload: Optional<Tag>): String? =
    (payload.orElse(null) as? CompoundTag)?.getString("dr_click")?.orElse(null)

  // ---------------------------------------------------------------- menus and items

  // The menu's own slots. The player's inventory follows them.
  private fun containerItems(menu: AbstractContainerMenu): Map<Int, MenuItem> {
    val out = HashMap<Int, MenuItem>()
    for ((index, slot) in menu.slots.withIndex()) {
      if (slot.container is Inventory) break
      val stack = slot.item
      if (stack.isEmpty) continue
      out[index] = menuItem(stack)
    }
    return out
  }

  private fun menuItem(stack: ItemStack) = MenuItem(
    BuiltInRegistries.ITEM.getKey(stack.item).toString(),
    stack.hoverName.string,
    stack.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty(),
  )

  // DR's weapon sits in the first hotbar slot
  private fun gearStacks(player: Player): Map<String, ItemStack> = linkedMapOf(
    "helmet" to player.getItemBySlot(EquipmentSlot.HEAD),
    "chestplate" to player.getItemBySlot(EquipmentSlot.CHEST),
    "leggings" to player.getItemBySlot(EquipmentSlot.LEGS),
    "boots" to player.getItemBySlot(EquipmentSlot.FEET),
    "weapon" to player.inventory.getItem(0),
    "offhand" to player.offhandItem,
  )

  private fun gearFingerprint(player: Player) =
    gearStacks(player).entries.joinToString("|") { (slot, stack) -> "$slot=${if (stack.isEmpty) "" else stack.hoverName.string}" }

  private fun equipment(player: Player, s: ExportSession): Map<String, ExportItem> {
    val stacks = gearStacks(player).toMutableMap()
    // The weapon the stats were read with is the one named as the source of Melee Damage, wherever it's kept
    val weaponName = s.tabs.filterKeys { it.hand == "main_hand" }.values.flatMap { it.stats }
      .firstOrNull { it.stat == "Melee Damage" }?.sources?.firstOrNull()?.name
    if (weaponName != null && stacks["weapon"]?.hoverName?.string != weaponName) {
      val inventory = player.inventory
      (0 until inventory.containerSize).map(inventory::getItem).firstOrNull { it.hoverName.string == weaponName }
        ?.let { stacks["weapon"] = it }
    }
    return stacks.filterValues { !it.isEmpty }.mapValues { (_, stack) -> exportItem(stack) }
  }

  private fun exportItem(stack: ItemStack): ExportItem {
    val custom = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()
    // DR keeps its item data under the plugin's namespace
    val dr = custom?.getCompound("PublicBukkitValues")?.orElse(null)
    fun int(key: String) = dr?.getInt("dr:$key")?.orElse(null) ?: custom?.getInt(key)?.orElse(null)
    fun string(key: String) = dr?.getString("dr:$key")?.orElse(null) ?: custom?.getString(key)?.orElse(null)
    fun ints(key: String): Map<String, Int> {
      val tag: CompoundTag = dr?.getCompound("dr:$key")?.orElse(null) ?: return emptyMap()
      return tag.keySet().mapNotNull { k -> tag.getInt(k).orElse(null)?.let { k.removePrefix("dr:") to it } }.toMap()
    }

    val kind = when {
      stack.`is`(Items.CROSSBOW) -> "crossbow"
      stack.`is`(ItemTags.SWORDS) -> "sword"
      stack.`is`(ItemTags.AXES) -> "axe"
      stack.`is`(ItemTags.SHOVELS) -> "mace"
      stack.`is`(ItemTags.HOES) -> "scythe"
      else -> null
    }
    val item = menuItem(stack)
    return ExportItem(
      name = item.name,
      itemId = item.id,
      kind = kind,
      type = string("type"),
      tier = int("tier"),
      rarity = string("rarity"),
      enchantLevel = int("enchant_level"),
      augmentations = ints("augmentations"),
      imprints = ints("imprints"),
      lore = item.lore,
    )
  }

  // ---------------------------------------------------------------- guild village

  // Remembers the guild village Weaponsmith's and Armorsmith's upgrades whenever their Upgrades are shown, since Reduced
  // Energy Cost appears nowhere else
  private object GuildVillageMemory {
    private val buildingTitles = setOf("Weaponsmith", "Armorsmith")
    private val file: Path = FabricLoader.getInstance().configDir.resolve("dr_improvement_mod_guild_village.json")
    private val type = object : TypeToken<MutableMap<String, ExportGuildBuilding>>() {}.type
    private var buildings: MutableMap<String, ExportGuildBuilding>? = null

    private fun loaded(): MutableMap<String, ExportGuildBuilding> = buildings ?: run {
      val read: MutableMap<String, ExportGuildBuilding>? = try {
        if (Files.exists(file)) SetExportBuilder.gson.fromJson(Files.readString(file), type) else null
      } catch (_: Exception) {
        null
      }
      (read ?: linkedMapOf()).also { buildings = it }
    }

    fun buildings(): Map<String, ExportGuildBuilding> = loaded().toMap()

    fun watches(title: String) = title in buildingTitles

    fun observe(view: DialogView) {
      val title = view.title
      if (title !in buildingTitles) return
      // A town's shop by the same name, or the building's other tab, have no upgrades in them
      val upgrades = SetExportPages.parseGuildUpgrades(view)
      if (upgrades.isEmpty()) return
      val known = loaded()
      if (known[title]?.upgrades == upgrades) return
      val now = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
      known[title] = ExportGuildBuilding(now, upgrades)
      try {
        Files.writeString(file, SetExportBuilder.gson.toJson(known))
      } catch (_: Exception) {
      }
    }
  }
}
