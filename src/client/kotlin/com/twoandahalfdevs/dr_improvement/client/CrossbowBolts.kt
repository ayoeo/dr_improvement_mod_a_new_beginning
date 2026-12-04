package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

// The bolts loaded in the crossbow DR has players carry in their off hand, up to 3. DR shows them as the stack's count,
// raising its max stack size to fit, but a stack can't go below 1. So at a count of 1 the model state DR names in the
// custom model data tells a loaded bolt from none: "loaded", or "pull_0" to "pull_2" while it's being drawn back.
object CrossbowBolts {
  const val MAX_BOLTS = 3
  private const val LOADED = "loaded"

  fun loaded(count: Int, modelState: String?): Int = when {
    count > 1 -> count
    modelState == LOADED -> 1
    else -> 0
  }

  // Null when [stack] isn't a crossbow
  fun loaded(stack: ItemStack): Int? {
    if (!stack.`is`(Items.CROSSBOW)) return null
    return loaded(stack.count, stack.get(DataComponents.CUSTOM_MODEL_DATA)?.getString(0))
  }

  // The potion counter's green, yellow and red: full, some, none
  fun countColor(bolts: Int): Int = when {
    bolts >= MAX_BOLTS -> 0x52FF80
    bolts >= 1 -> 0xEEFF6B
    else -> 0xFA5043
  }
}
