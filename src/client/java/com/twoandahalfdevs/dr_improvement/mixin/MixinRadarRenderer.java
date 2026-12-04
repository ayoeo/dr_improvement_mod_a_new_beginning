package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.twoandahalfdevs.dr_improvement.client.ModConfig;
import com.twoandahalfdevs.dr_improvement.client.PlayerNametags;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.ChatFormatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.joml.Matrix4f;
import xaero.common.graphics.CustomRenderTypes;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.hud.minimap.element.render.MinimapElementGraphics;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.lib.client.graphics.XaeroBufferProvider;
import xaero.lib.client.graphics.font.util.FontUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Mixin(value = xaero.hud.minimap.radar.render.element.RadarRenderer.class, remap = false)
public class MixinRadarRenderer {
  @Shadow
  private double labelScale;

  @Shadow
  private int displayY;

  // Players are held until the rest of the radar has flushed, then drawn on top of it without depth testing. Friendly
  // players go first so enemies end up on top of them. Xaero's flush draws text before dots, so each set of dots is
  // flushed before the labels that go over it.
  @Unique
  private final List<Runnable> friendlyDots = new ArrayList<>();

  @Unique
  private final List<Runnable> friendlyLabels = new ArrayList<>();

  @Unique
  private final List<Runnable> enemyDots = new ArrayList<>();

  @Unique
  private final List<Runnable> enemyLabels = new ArrayList<>();

  @Inject(method = "renderElement(Lnet/minecraft/world/entity/Entity;ZZDFDDLxaero/hud/minimap/element/render/MinimapElementRenderInfo;Lxaero/hud/minimap/element/render/MinimapElementGraphics;Lxaero/lib/client/graphics/XaeroBufferProvider;)Z", at = @At("HEAD"), cancellable = true)
  private void filterNPCs(Entity entity, boolean highlighted, boolean outOfBounds, double optionalDepth, float optionalScale, double partialX, double partialY, MinimapElementRenderInfo renderInfo, MinimapElementGraphics guiGraphics, XaeroBufferProvider vanillaBufferSource, CallbackInfoReturnable<Boolean> cir) {
    if (!(entity instanceof Player player) || !ModConfig.INSTANCE.getSettings().getFilterNPCsFromMinimap())
      return;

    if (PlayerNametags.isNpc(player)) {
      cir.cancel();
    }
  }

  // DR draws player nametags as text display passengers (a see-through and an opaque copy of the same text) rather
  // than team prefixes and suffixes. While the player sneaks, the see-through copy is blanked. Those only arrive after
  // the player spawns, so fall back to the display name.
  @Unique
  private static Component minimapName(Entity e) {
    for (Entity passenger : e.getPassengers()) {
      if (passenger instanceof Display.TextDisplay textDisplay && !textDisplay.getText().getString().isEmpty()) {
        return textDisplay.getText();
      }
    }

    return e.getDisplayName();
  }

  // When a player logs out, DR leaves a mannequin in their place with the same nametag passengers. Avatar covers both.
  @Unique
  private static boolean isPlayerLike(Entity e) {
    return e instanceof Avatar;
  }

  @Unique
  private static boolean isFriendly(Entity e) {
    return PlayerNametags.isFriendly(minimapName(e));
  }

  @Unique
  private static void drawLayer(List<Runnable> draws, XaeroBufferProvider bufferProvider) {
    if (draws.isEmpty()) {
      return;
    }

    draws.forEach(Runnable::run);
    draws.clear();
    bufferProvider.endBatch();
  }

  @WrapOperation(method = "renderDot", at = @At(value = "INVOKE", target = "Lxaero/hud/render/util/RenderBufferUtil;addTexturedColoredRect(Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFIIIIFFFFF)V"))
  private void deferPlayerDot(Matrix4f pose, VertexConsumer buffer, float x, float y, int u, int v, int w, int h, float r, float g, float b, float a, float textureSize, Operation<Void> original, @Local(argsOnly = true) Entity e, @Local(argsOnly = true) XaeroBufferProvider bufferProvider) {
    if (!ModConfig.INSTANCE.getSettings().getFixNamesForMinimap() || !isPlayerLike(e)) {
      original.call(pose, buffer, x, y, u, v, w, h, r, g, b, a, textureSize);
      return;
    }

    var dotPose = new Matrix4f(pose);
    (isFriendly(e) ? this.friendlyDots : this.enemyDots).add(() -> original.call(
      dotPose, bufferProvider.getBuffer(CustomRenderTypes.GUI_BILINEAR_NO_DEPTH), x, y, u, v, w, h, r, g, b, a, textureSize
    ));
  }

  // DR's nametag has a health bar on the lines below the name, which the minimap leaves out
  @Unique
  private static MutableComponent firstLine(Component text) {
    MutableComponent line = Component.empty();
    text.visit((style, segment) -> {
      int newline = segment.indexOf('\n');
      line.append(Component.literal(newline < 0 ? segment : segment.substring(0, newline)).setStyle(style));
      return newline < 0 ? Optional.empty() : FormattedText.STOP_ITERATION;
    }, Style.EMPTY);
    return line;
  }

  @Inject(method = "renderLabel", at = @At("HEAD"), cancellable = true)
  private void fixNametags(Entity e, Entity renderEntity, boolean name, double optionalScale, PoseStack matrixStack, XaeroBufferProvider bufferSource, CallbackInfo ci) {
    if (!ModConfig.INSTANCE.getSettings().getFixNamesForMinimap() || !isPlayerLike(e)) return;

    // Do it ourselves
    ci.cancel();

    double dotNameScale = this.labelScale * optionalScale * (1.0 + (ModConfig.INSTANCE.getSettings().getMinimapNameScale() * 0.01f));
    matrixStack.scale((float) dotNameScale, (float) dotNameScale, 1.0F);
    String yValueString = null;
    if (this.displayY > 0) {
      int yInt = (int) Math.floor(e.getY());
      int pYInt = (int) Math.floor(renderEntity.getY());
      if (this.displayY == 1) {
        yValueString = "" + yInt;
      } else if (this.displayY == 2) {
        yValueString = "" + (yInt - pYInt);
      } else {
        yValueString = "";
      }

      if (yValueString.isEmpty()) {
        yValueString = "-";
      }
    }

    var font = Minecraft.getInstance().font;
    MutableComponent label = null;
    if (name) {
      var displayName = minimapName(e);
      if (displayName == null) {
        return;
      }
      label = firstLine(displayName);
      if (this.displayY > 0) {
        label.append(Component.literal(" (" + yValueString + ")").copy().setStyle(Style.EMPTY.withColor(ChatFormatting.GRAY)));
      }
    } else if (this.displayY > 0) {
      label = Component.literal(yValueString);
    }

    if (label != null) {
      var pose = new Matrix4f(matrixStack.last().pose());
      var text = label;
      float x = -font.width(label) / 2;
      (isFriendly(e) ? this.friendlyLabels : this.enemyLabels).add(() -> {
        var labelPose = new PoseStack();
        labelPose.last().pose().set(pose);
        FontUtils.drawPiercingText(labelPose, text, x, 0.0F, -1, true, bufferSource);
      });
    }
  }

  @Inject(method = "postRender", at = @At("TAIL"))
  private void drawPlayers(MinimapElementRenderInfo renderInfo, XaeroBufferProvider xaeroBufferProvider, MultiTextureRenderTypeRendererProvider multiTextureRenderTypeRenderers, CallbackInfo ci) {
    drawLayer(this.friendlyDots, xaeroBufferProvider);
    drawLayer(this.friendlyLabels, xaeroBufferProvider);
    drawLayer(this.enemyDots, xaeroBufferProvider);
    drawLayer(this.enemyLabels, xaeroBufferProvider);
  }
}
