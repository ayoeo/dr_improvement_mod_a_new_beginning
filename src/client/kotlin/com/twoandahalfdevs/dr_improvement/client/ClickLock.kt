package com.twoandahalfdevs.dr_improvement.client

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.Options
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.tags.ItemTags
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

// Like Windows ClickLock for mining: holding left click with a pickaxe keeps it held until the hotbar slot changes, and
// holding it again unlocks it. Switching to an ability and back keeps the lock. This only ever sets whether the attack
// mapping is down, so all mining is vanilla's own held-key handling.
object ClickLock {
  private const val INDICATOR_COLOR = 0x8CFFFFFF.toInt()

  // Whether left click is physically held in-game
  private var held = false

  // When the current press started, or null if it didn't start on the selected slot
  private var pressedAt: Long? = null

  // The hotbar slot the lock belongs to, or null when unlocked
  private var lockedSlot: Int? = null

  // Vanilla's toggle mode already latches the key, and turns setDown(true) into a flip
  private fun enabled(options: Options) = ModConfig.settings.clickLock && !options.toggleAttack().get()

  private fun isLockable(stack: ItemStack) = stack.`is`(ItemTags.PICKAXES)

  // DR's ability artifacts are player heads
  private fun isAbility(stack: ItemStack) = stack.`is`(Items.PLAYER_HEAD)

  // Lets go of attack unless left click is physically held
  private fun release(options: Options) {
    if (!held) {
      options.keyAttack.setDown(false)
    }
  }

  private fun unlock(options: Options) {
    lockedSlot = null
    release(options)
  }

  // Wraps vanilla applying an in-game mouse button change to the key mappings
  fun onMouseButton(key: InputConstants.Key, pressed: Boolean, applyVanilla: Runnable) {
    val minecraft = Minecraft.getInstance()
    val options = minecraft.options
    val attack = options.keyAttack
    val inventory = minecraft.player?.inventory
    if (inventory == null || !attack.matches(key)) {
      applyVanilla.run()
      return
    }

    val slot = inventory.selectedSlot
    val now = Util.getMillis()
    var keepDown = false

    if (pressed) {
      held = true
      pressedAt = now
    } else {
      // Opening a screen releases every mapping and presses inside screens never get here,
      // so pressedAt only belongs to this release if attack is still down
      val pressedAt = pressedAt
      if (attack.isDown && pressedAt != null && now - pressedAt >= ModConfig.settings.clickLockHoldMillis) {
        if (lockedSlot == slot) {
          lockedSlot = null
        } else if (enabled(options) && isLockable(inventory.selectedItem)) {
          lockedSlot = slot
        }
      }
      held = false
      this.pressedAt = null
      keepDown = enabled(options) && lockedSlot == slot
    }

    applyVanilla.run()
    if (keepDown) {
      attack.setDown(true)
    }
  }

  // Runs at the end of every in-game input pass. Attack is only pressed again once a pass has seen it up, which clears
  // the attack delay vanilla sets when the mouse is re-grabbed after a screen. It's never pressed while a screen is
  // open, including one this pass just opened, so it's up when vanilla first checks it after the screen closes.
  fun afterHandleKeybinds() {
    val minecraft = Minecraft.getInstance()
    val options = minecraft.options
    val inventory = minecraft.player?.inventory ?: return
    val attack = options.keyAttack
    if (!attack.isDown) {
      held = false
      pressedAt = null
    }

    val lockedSlot = lockedSlot ?: return
    when {
      !enabled(options) -> unlock(options)
      minecraft.gui.screen() != null || minecraft.gui.overlay() != null -> Unit
      // Kept but not held while an ability is selected
      inventory.selectedSlot != lockedSlot -> Unit
      // The pickaxe may have broken or been moved out of the slot
      !isLockable(inventory.selectedItem) -> unlock(options)
      else -> attack.setDown(true)
    }
  }

  fun onSelectedSlotChanged(slot: Int, selected: ItemStack) {
    val options = Minecraft.getInstance().options

    // A press held through the switch neither locks nor unlocks the new slot
    pressedAt = null

    when (lockedSlot) {
      // Back from an ability, afterHandleKeybinds presses attack again
      null, slot -> Unit
      // Let go before this input pass can attack with the ability
      else -> if (isAbility(selected)) release(options) else unlock(options)
    }
  }

  fun reset() {
    held = false
    pressedAt = null
    lockedSlot = null
  }

  // A small bar left of the crosshair while left click is locked
  fun extractIndicator(context: GuiGraphicsExtractor) {
    val minecraft = Minecraft.getInstance()
    if (lockedSlot == null || !enabled(minecraft.options)) return

    // Vanilla draws the 15px crosshair from (size - 15) / 2, so this is its middle pixel
    val x = (minecraft.window.guiScaledWidth - 15) / 2 + 7
    val y = (minecraft.window.guiScaledHeight - 15) / 2 + 7
    context.fill(x - 12, y - 3, x - 10, y + 4, INDICATOR_COLOR)
  }
}
