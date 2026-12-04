package com.twoandahalfdevs.dr_improvement.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.twoandahalfdevs.dr_improvement.client.MovablePanels;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Draws each moved panel with its own projection, shifted by how far it moved
@Mixin(GuiRenderer.class)
public class GuiRendererMixin {
  // Once the GUI's projection is set and before its render passes open, as buffers can't be written during one
  @Inject(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setProjectionMatrix(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/ProjectionType;)V", shift = At.Shift.AFTER))
  private void uploadPanelProjections(CallbackInfo ci) {
    MovablePanels.uploadProjections();
  }

  @WrapOperation(method = "executeDraw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;drawIndexed(IIIII)V"))
  private void drawMovedPanel(RenderPass renderPass, int indexCount, int instanceCount, int firstIndex, int baseVertex, int firstInstance, Operation<Void> original, @Local RenderPipeline pipeline) {
    GpuBufferSlice projection = MovablePanels.projectionFor(pipeline);
    if (projection == null) {
      original.call(renderPass, indexCount, instanceCount, firstIndex, baseVertex, firstInstance);
      return;
    }

    renderPass.setUniform("Projection", projection);
    original.call(renderPass, indexCount, instanceCount, firstIndex, baseVertex, firstInstance);
    // Back to the GUI's for the draws after it
    renderPass.setUniform("Projection", RenderSystem.getProjectionMatrixBuffer());
  }
}
