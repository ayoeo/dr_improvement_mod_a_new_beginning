package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.platform.NativeImage;
import com.twoandahalfdevs.dr_improvement.client.ArtGlyphs;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.io.IOException;
import java.io.InputStream;

// Measures glyphs drawn from art against the texture DR lays its HUD out for (see ArtGlyphs)
@Mixin(BitmapProvider.Definition.class)
public abstract class BitmapProviderDefinitionMixin {
  @Shadow
  @Final
  private Identifier file;

  @Shadow
  @Final
  private int height;

  @WrapOperation(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/font/providers/BitmapProvider$Definition;getActualGlyphWidth(Lcom/mojang/blaze3d/platform/NativeImage;IIII)I"))
  private int measureAsLaidOut(BitmapProvider.Definition definition, NativeImage image, int glyphWidth, int glyphHeight, int slotX, int slotY, Operation<Integer> original, @Local(argsOnly = true) ResourceManager resourceManager, @Share("layoutWidths") LocalRef<int[]> layoutWidths) {
    int drawnWidth = original.call(definition, image, glyphWidth, glyphHeight, slotX, slotY);
    int columns = image.getWidth() / glyphWidth;
    if (layoutWidths.get() == null) {
      layoutWidths.set(measureLayout(definition, resourceManager, columns, image.getHeight() / glyphHeight, original));
    }

    int[] widths = layoutWidths.get();
    if (widths.length == 0) {
      return drawnWidth;
    }
    return ArtGlyphs.matchingWidth(widths[1 + slotY * columns + slotX], widths[0], drawnWidth, glyphHeight, this.height);
  }

  // Once per texture, as a font's glyphs are read from it: the layout texture's cell height, then the width measured
  // in each of its cells, or nothing to measure the drawn texture as vanilla does
  private int[] measureLayout(BitmapProvider.Definition definition, ResourceManager resourceManager, int columns, int rows, Operation<Integer> original) {
    if (!ArtGlyphs.isArt(this.file)) {
      return new int[0];
    }
    Resource layout = ArtGlyphs.layoutTexture(resourceManager, this.file.withPrefix("textures/"));
    if (layout == null) {
      return new int[0];
    }

    try (InputStream stream = layout.open(); NativeImage image = NativeImage.read(stream)) {
      int cellWidth = image.getWidth() / columns;
      int cellHeight = image.getHeight() / rows;
      int[] widths = new int[1 + columns * rows];
      widths[0] = cellHeight;
      for (int y = 0; y < rows; y++) {
        for (int x = 0; x < columns; x++) {
          widths[1 + y * columns + x] = original.call(definition, image, cellWidth, cellHeight, x, y);
        }
      }
      return widths;
    } catch (IOException | RuntimeException e) {
      // Measured as drawn, as vanilla would
      return new int[0];
    }
  }
}
