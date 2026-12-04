package com.twoandahalfdevs.dr_improvement.client

import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceManager
import kotlin.math.ceil

// Font glyphs drawn from art rather than lettering, like the class icons and mob heads DR's HUD borrows from vanilla's
// item and entity textures. DR's server spaces its HUD around those glyphs as its own pack and vanilla draw them, and a
// bitmap glyph's advance comes from how wide its texture draws it, so a pack redrawing one narrower or wider moves
// everything after it, such as a party member's row. Their advances are measured from the texture DR lays out for
// instead, while the art drawn is still the pack's.
object ArtGlyphs {
  private val DR_FONT = Identifier.fromNamespaceAndPath("dungeonrealms", "font/hud.json")
  private const val VANILLA = "vanilla"

  // Lettering textures keep the widths they draw, as a font pack means them to
  @JvmStatic
  fun isArt(file: Identifier): Boolean = !file.path.startsWith("font/")

  // The version of a texture DR lays its HUD out for: its own pack's if it has one, or else vanilla's. Null when DR's
  // pack isn't loaded, or when that's the version drawn anyway.
  @JvmStatic
  fun layoutTexture(resourceManager: ResourceManager, texture: Identifier): Resource? {
    val drPacks = resourceManager.getResourceStack(DR_FONT).mapTo(HashSet()) { it.sourcePackId() }
    if (drPacks.isEmpty()) return null
    // Lowest priority first
    val versions = resourceManager.getResourceStack(texture)
    val layout = versions.lastOrNull { it.sourcePackId() in drPacks }
      ?: versions.firstOrNull { it.sourcePackId() == VANILLA }
      ?: return null
    return if (layout === versions.lastOrNull()) null else layout
  }

  // The width to measure a glyph as, in its drawn texture's pixels, for it to advance as far as it does in the layout
  // texture, or [drawnWidth] when no width does. [height] is the glyph's height in the font, and each cell height its
  // texture's.
  @JvmStatic
  fun matchingWidth(layoutWidth: Int, layoutCellHeight: Int, drawnWidth: Int, drawnCellHeight: Int, height: Int): Int {
    val target = advance(layoutWidth, height.toFloat() / layoutCellHeight)
    val scale = height.toFloat() / drawnCellHeight
    if (advance(drawnWidth, scale) == target) return drawnWidth
    // The narrowest width rounding up to the target's advance
    val width = ceil((target - 1.5) / scale).toInt().coerceAtLeast(0)
    return if (advance(width, scale) == target) width else drawnWidth
  }

  // As BitmapProvider works a glyph's advance out from the width it measures
  @JvmStatic
  fun advance(width: Int, scale: Float): Int = (0.5 + width * scale).toInt() + 1
}
