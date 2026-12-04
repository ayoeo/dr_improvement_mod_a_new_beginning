package com.twoandahalfdevs.dr_improvement.mixin;

import com.twoandahalfdevs.dr_improvement.client.DrHud;
import com.twoandahalfdevs.dr_improvement.client.DrImprovementModClientKt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPlayNetworkHandlerMixin extends ClientCommonPacketListenerImpl {
  protected ClientPlayNetworkHandlerMixin(Minecraft client, Connection connection, CommonListenerCookie connectionState) {
    super(client, connection, connectionState);
  }

  @Inject(method = "handleTabListCustomisation", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
  private void readTabHeader(ClientboundTabListPacket packet, CallbackInfo ci) {
    DrHud.onTabHeader(packet.header());
  }

  @Inject(method = "handleSystemChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
  public void onGameMessageHead(ClientboundSystemChatPacket packet, CallbackInfo ci) {
    var content = packet.content();
    if (!packet.overlay()) {
      DrImprovementModClientKt.INSTANCE.onChatMessage(content.getString());
    }
  }

  @Inject(method = "handlePlayerChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
  public void onChatMessageHead(ClientboundPlayerChatPacket packet, CallbackInfo ci) {
    packet.unsignedContent().ifPresent(content -> DrImprovementModClientKt.INSTANCE.onChatMessage(content.getString()));
  }

  // DR counts a fish's buff down on the action bar
  @Inject(method = "setActionBarText", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
  private void readActionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
    DrHud.onActionBar(packet.text());
  }

  // Once the data is applied, to read it off the entity
  @Inject(method = "handleSetEntityData", at = @At("TAIL"))
  private void readEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
    DrHud.onEntityData(packet.id());
  }
}
