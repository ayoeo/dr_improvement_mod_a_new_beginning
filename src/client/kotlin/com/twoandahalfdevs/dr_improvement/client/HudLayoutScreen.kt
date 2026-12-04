package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.ceil
import kotlin.math.floor

// Where the player drags DR's panels about over the live HUD, lining them up with the screen's edges and middle, with
// each other and with the tab menu, or nudges the selected one with the arrow keys. A selected panel can be kept for
// the tab menu instead, showing only while it's open, and the tab menu can be held open here to place it there.
class HudLayoutScreen : Screen(Component.literal("HUD Layout")) {
  // A panel being dragged: how far it had moved from where DR draws it as the drag began, where the mouse was then, and
  // what it lines up with now
  private class Drag(val panel: HudPanel, val dx: Float, val dy: Float, val mouseX: Double, val mouseY: Double) {
    var snap: Snap? = null
  }

  private var selected: HudPanel? = null
  private var drag: Drag? = null
  // Whether the arrow keys have moved a panel since the layout was saved
  private var nudged = false

  private lateinit var tabMenuButton: Button
  private lateinit var showInButton: Button
  private lateinit var resetButton: Button

  override fun init() {
    MovablePanels.editing = true

    val buttons = 5
    var x = (width - buttons * BUTTON_WIDTH - (buttons - 1) * BUTTON_GAP) / 2
    val y = height - 28
    fun place(button: Button): Button {
      button.setX(x)
      button.setY(y)
      x += BUTTON_WIDTH + BUTTON_GAP
      return addRenderableWidget(button)
    }

    tabMenuButton = place(button(tabMenuLabel()) {
      MovablePanels.holdingTabMenu = !MovablePanels.holdingTabMenu
      it.message = tabMenuLabel()
    })
    showInButton = place(button(Component.empty()) { selected?.let(::toggleTabMenu) })
    resetButton = place(button(Component.literal("Reset")) { selected?.let(::reset) })
    place(button(Component.literal("Reset all")) {
      ModConfig.settings.hudPanels.clear()
      ModConfig.save()
      updateButtons()
    })
    place(button(Component.literal("Done")) { onClose() })
    updateButtons()
  }

  override fun removed() {
    MovablePanels.editing = false
    MovablePanels.holdingTabMenu = false
    ModConfig.save()
  }

  override fun isPauseScreen() = false

  // The HUD stays clear to see under the panels' outlines
  override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {}

  override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
    drag?.snap?.let { extractGuides(graphics, it) }

    var anyShown = false
    for (panel in HudPanel.entries) {
      val rect = MovablePanels.shownRect(panel) ?: continue
      anyShown = true
      // A panel kept for the tab menu only draws while it's open, so it's outlined fainter until then
      val hidden = settings(panel)?.tabMenu == true && !MovablePanels.holdingTabMenu
      val colour = when {
        panel == selected -> SELECTED
        hidden -> HIDDEN
        else -> OUTLINE
      }
      val left = floor(rect.left).toInt()
      val top = floor(rect.top).toInt()
      graphics.outline(left, top, ceil(rect.right).toInt() - left, ceil(rect.bottom).toInt() - top, colour)

      val label = if (settings(panel)?.tabMenu == true) "${panel.label} (tab menu)" else panel.label
      val labelX = left.coerceIn(0, (width - font.width(label)).coerceAtLeast(0))
      val labelY = if (top >= font.lineHeight + 1) top - font.lineHeight - 1 else ceil(rect.bottom).toInt() + 2
      graphics.text(font, label, labelX, labelY, colour)
    }

    if (anyShown) {
      val moving = "Drag a panel, or select one and use the arrow keys (hold Shift for 5 pixels)."
      graphics.centeredText(font, moving, width / 2, height - 53, OUTLINE)
      val snapping = "Hold Ctrl to drag without snapping. Right-click a panel to put it back."
      graphics.centeredText(font, snapping, width / 2, height - 42, OUTLINE)
    } else {
      graphics.centeredText(font, "No panels on screen", width / 2, height - 42, OUTLINE)
    }
    super.extractRenderState(graphics, mouseX, mouseY, a)
  }

  // A line across the screen at each the dragged panel lines up with, on the pixels its side there is drawn on: the
  // last for its right or bottom, which is past what it draws
  private fun extractGuides(graphics: GuiGraphicsExtractor, snap: Snap) {
    fun pixel(line: SnapLine) = if (line.side == PanelEdge.END) ceil(line.at).toInt() - 1 else floor(line.at).toInt()
    snap.x?.let { line -> pixel(line).let { graphics.fill(it, 0, it + 1, height, GUIDE) } }
    snap.y?.let { line -> pixel(line).let { graphics.fill(0, it, width, it + 1, GUIDE) } }
  }

  override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
    if (super.mouseClicked(event, doubleClick)) return true

    val panel = HudPanel.entries.lastOrNull { MovablePanels.shownRect(it)?.contains(event.x(), event.y()) == true }
    selected = panel
    updateButtons()
    if (panel == null) return false

    when (event.button()) {
      InputConstants.MOUSE_BUTTON_LEFT -> {
        val (dx, dy) = shiftOf(panel) ?: return true
        drag = Drag(panel, dx, dy, event.x(), event.y())
      }
      InputConstants.MOUSE_BUTTON_RIGHT -> reset(panel)
    }
    return true
  }

  override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
    val drag = drag ?: return super.mouseDragged(event, dx, dy)
    val default = MovablePanels.defaultRect(drag.panel) ?: return true
    val (screenWidth, screenHeight) = MovablePanels.guiSize()
    val mouseDx = (event.x() - drag.mouseX).toFloat()
    val mouseDy = (event.y() - drag.mouseY).toFloat()
    val wanted = default.moved(drag.dx + mouseDx, drag.dy + mouseDy)
    val snap = if (minecraft.hasControlDown()) {
      Snap(wanted, null, null)
    } else {
      PanelLayout.snap(wanted, snapTargets(drag.panel, screenWidth, screenHeight))
    }
    drag.snap = snap
    editSettings(drag.panel).placement = PanelLayout.placementFor(
      default,
      snap.rect.left - default.left,
      snap.rect.top - default.top,
      screenWidth,
      screenHeight,
    )
    return true
  }

  override fun mouseReleased(event: MouseButtonEvent): Boolean {
    if (drag == null) return super.mouseReleased(event)
    drag = null
    ModConfig.save()
    return true
  }

  override fun keyPressed(event: KeyEvent): Boolean {
    val panel = selected ?: return super.keyPressed(event)
    val step = if (event.hasShiftDown()) BIG_NUDGE else 1
    val (dx, dy) = when {
      event.isLeft -> -step to 0
      event.isRight -> step to 0
      event.isUp -> 0 to -step
      event.isDown -> 0 to step
      else -> return super.keyPressed(event)
    }
    if (drag == null) nudge(panel, dx, dy)
    return true
  }

  override fun keyReleased(event: KeyEvent): Boolean {
    if (nudged && (event.isLeft || event.isRight || event.isUp || event.isDown)) {
      nudged = false
      ModConfig.save()
    }
    return super.keyReleased(event)
  }

  // From where it shows now, as placed, so presses before it's next drawn each move it
  private fun nudge(panel: HudPanel, dx: Int, dy: Int) {
    val default = MovablePanels.defaultRect(panel) ?: return
    val (shownDx, shownDy) = shiftOf(panel) ?: return
    val (screenWidth, screenHeight) = MovablePanels.guiSize()
    editSettings(panel).placement =
      PanelLayout.placementFor(default, shownDx + dx, shownDy + dy, screenWidth, screenHeight)
    nudged = true
  }

  // How far a panel shows from where DR draws it
  private fun shiftOf(panel: HudPanel): Pair<Float, Float>? {
    val default = MovablePanels.defaultRect(panel) ?: return null
    val shown = MovablePanels.shownRect(panel) ?: return null
    return shown.left - default.left to shown.top - default.top
  }

  // The screen, the other panels, and the tab menu while it's open
  private fun snapTargets(panel: HudPanel, screenWidth: Float, screenHeight: Float): SnapTargets {
    val others = HudPanel.entries.filter { it != panel }.mapNotNull(MovablePanels::shownRect)
    return PanelLayout.snapTargets(others + listOfNotNull(MovablePanels.tabMenuRect()), screenWidth, screenHeight)
  }

  private fun toggleTabMenu(panel: HudPanel) {
    val panelSettings = editSettings(panel)
    panelSettings.tabMenu = !panelSettings.tabMenu
    tidy(panel)
    updateButtons()
  }

  private fun reset(panel: HudPanel) {
    editSettings(panel).placement = null
    tidy(panel)
  }

  private fun updateButtons() {
    val panel = selected
    showInButton.active = panel != null
    resetButton.active = panel != null
    val inTabMenu = panel != null && settings(panel)?.tabMenu == true
    showInButton.message = Component.literal(if (inTabMenu) "Show: Tab menu" else "Show: HUD")
  }

  private fun tabMenuLabel() = Component.literal(if (MovablePanels.holdingTabMenu) "Tab menu: On" else "Tab menu: Off")

  private fun settings(panel: HudPanel): PanelSettings? = ModConfig.settings.hudPanels[panel]

  private fun editSettings(panel: HudPanel) = ModConfig.settings.hudPanels.getOrPut(panel) { PanelSettings() }

  // Settings back to DR's own are dropped, and saved
  private fun tidy(panel: HudPanel) {
    if (settings(panel)?.isDefault == true) ModConfig.settings.hudPanels.remove(panel)
    ModConfig.save()
  }

  private fun button(message: Component, onPress: (Button) -> Unit): Button =
    Button.builder(message) { onPress(it) }.size(BUTTON_WIDTH, 20).build()

  companion object {
    private const val BUTTON_WIDTH = 80
    private const val BUTTON_GAP = 4
    // How far, in gui pixels, an arrow key moves a panel with Shift held
    private const val BIG_NUDGE = 5
    private const val OUTLINE = 0xC0FFFFFF.toInt()
    private const val HIDDEN = 0x60FFFFFF
    private const val SELECTED = 0xFFFFD84A.toInt()
    private const val GUIDE = 0xC04AD8FF.toInt()
  }
}
