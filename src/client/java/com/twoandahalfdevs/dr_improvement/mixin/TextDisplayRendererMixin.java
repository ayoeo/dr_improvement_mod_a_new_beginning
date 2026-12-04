package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.twoandahalfdevs.dr_improvement.client.NametagBars;
import com.twoandahalfdevs.dr_improvement.client.NametagIndicatorHolder;
import com.twoandahalfdevs.dr_improvement.client.NametagIndicators;
import com.twoandahalfdevs.dr_improvement.client.NametagMaxHealthHolder;
import com.twoandahalfdevs.dr_improvement.client.NametagShadow;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public class TextDisplayRendererMixin {
  @Unique
  private static final String EXTRACT_RENDER_STATE = "extractRenderState(Lnet/minecraft/world/entity/Display$TextDisplay;Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;F)V";

  @Unique
  private static final String SUBMIT_INNER = "submitInner(Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IF)V";

  @Shadow
  @Final
  private Font font;

  // The entity caches its split lines until its text changes, so DR's health bar line is swapped for the mod's as
  // they're split. The minimap reads the entity's text and keeps DR's.
  @WrapOperation(method = EXTRACT_RENDER_STATE, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Display$TextDisplay;cacheDisplay(Lnet/minecraft/world/entity/Display$TextDisplay$LineSplitter;)Lnet/minecraft/world/entity/Display$TextDisplay$CachedInfo;"))
  private Display.TextDisplay.CachedInfo swapHealthBar(Display.TextDisplay entity, Display.TextDisplay.LineSplitter splitter, Operation<Display.TextDisplay.CachedInfo> original) {
    Display.TextDisplay.LineSplitter swapping = (text, width) -> NametagBars.swapBarLine(splitter.split(text, width), (NametagMaxHealthHolder) entity);
    return original.call(entity, swapping);
  }

  // DR's nametags are text displays riding the player or mob. Other text displays, like holograms, keep vanilla's look,
  // and a mob's bar has a look of its own.
  @Inject(method = EXTRACT_RENDER_STATE, at = @At("TAIL"))
  private void extractIsNametag(Display.TextDisplay entity, TextDisplayEntityRenderState state, float partialTicks, CallbackInfo ci) {
    var holder = (NametagIndicatorHolder) state;
    holder.setDrIsNametag(entity.getVehicle() instanceof LivingEntity);
    holder.setDrBarLook(NametagBars.lookFor(entity.getVehicle()));
  }

  // DR's mob nametags are text displays riding the mob too, so element indicators work the same on both
  @Inject(method = EXTRACT_RENDER_STATE, at = @At("TAIL"))
  private void extractIndicatorRow(Display.TextDisplay entity, TextDisplayEntityRenderState state, float partialTicks, CallbackInfo ci) {
    var holder = (NametagIndicatorHolder) state;
    holder.setDrReservesIndicatorRow(NametagIndicators.reservesRow(entity.getVehicle()));

    // Skips the see-through copy DR blanks while the entity sneaks, like the name itself
    var textState = state.textRenderState;
    if (textState != null && !textState.text().getString().isEmpty()) {
      holder.setDrIndicatorRow(NametagIndicators.rowFor(entity.getVehicle(), NametagBars.elements(state.cachedInfo)));
    }
  }

  // The room the mod's bars take beyond vanilla's lines of text, and the indicator row under the text
  @Unique
  private static float extraHeight(TextDisplayEntityRenderState state) {
    var holder = (NametagIndicatorHolder) state;
    float indicatorRowGap = holder.getDrReservesIndicatorRow() ? NametagIndicators.ROW_GAP : 0.0F;
    return NametagBars.extraHeight(state.cachedInfo, holder.getDrBarLook()) + indicatorRowGap;
  }

  // The text is anchored at its bottom, so this moves the whole nametag up to leave room for the bars and the row
  @WrapOperation(method = SUBMIT_INNER, at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;translate(FFF)Lorg/joml/Matrix4f;"))
  private Matrix4f raiseForExtraRoom(Matrix4f pose, float x, float y, float z, Operation<Matrix4f> original, @Local(argsOnly = true) TextDisplayEntityRenderState state) {
    return original.call(pose, x, y - extraHeight(state), z);
  }

  @WrapOperation(method = SUBMIT_INNER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitTextBackground(Lcom/mojang/blaze3d/vertex/PoseStack;FFFFILnet/minecraft/client/gui/Font$DisplayMode;I)V"))
  private void extendBackgroundForExtraRoom(SubmitNodeCollector collector, PoseStack poseStack, float x0, float y0, float x1, float y1, int color, Font.DisplayMode displayMode, int lightCoords, Operation<Void> original, @Local(argsOnly = true) TextDisplayEntityRenderState state) {
    original.call(collector, poseStack, x0, y0, x1, y1 + extraHeight(state), color, displayMode, lightCoords);
  }

  // Lines under a bar move down past the extra room it takes, and a nametag's lines get the mod's shadow unless DR asks
  // for vanilla's
  @WrapOperation(method = SUBMIT_INNER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitText(Lcom/mojang/blaze3d/vertex/PoseStack;FFLnet/minecraft/util/FormattedCharSequence;ZLnet/minecraft/client/gui/Font$DisplayMode;IIII)V"))
  private void submitLine(SubmitNodeCollector collector, PoseStack poseStack, float x, float y, FormattedCharSequence text, boolean dropShadow, Font.DisplayMode displayMode, int lightCoords, int color, int backgroundColor, int outlineColor, Operation<Void> original, @Local(argsOnly = true) TextDisplayEntityRenderState state, @Local Display.TextDisplay.CachedLine line) {
    var holder = (NametagIndicatorHolder) state;
    float lineY = y + NametagBars.extraAbove(state.cachedInfo, line, holder.getDrBarLook());
    if (holder.getDrIsNametag() && !dropShadow) {
      NametagShadow.submit(collector, poseStack, x, lineY, text, displayMode, lightCoords, color);
    }
    original.call(collector, poseStack, x, lineY, text, dropShadow, displayMode, lightCoords, color, backgroundColor, outlineColor);
  }

  @Inject(method = SUBMIT_INNER, at = @At("TAIL"))
  private void submitHealthBar(TextDisplayEntityRenderState state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords, float interpolationProgress, CallbackInfo ci) {
    NametagBars.submit(state, poseStack, submitNodeCollector, lightCoords, interpolationProgress, this.font);
  }

  @Inject(method = SUBMIT_INNER, at = @At("TAIL"))
  private void submitIndicatorRow(TextDisplayEntityRenderState state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords, float interpolationProgress, CallbackInfo ci) {
    var holder = (NametagIndicatorHolder) state;
    var row = holder.getDrIndicatorRow();
    if (row != null) {
      NametagIndicators.submit(row, state.textRenderState, state.cachedInfo, holder.getDrBarLook(), poseStack, submitNodeCollector, lightCoords, interpolationProgress);
    }
  }
}
