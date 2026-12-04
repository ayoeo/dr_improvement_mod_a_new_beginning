package com.twoandahalfdevs.dr_improvement.mixin;

import com.twoandahalfdevs.dr_improvement.client.NametagBars;
import com.twoandahalfdevs.dr_improvement.client.NametagIndicatorHolder;
import com.twoandahalfdevs.dr_improvement.client.NametagIndicators;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(TextDisplayEntityRenderState.class)
public class TextDisplayEntityRenderStateMixin implements NametagIndicatorHolder {
  @Unique
  private boolean isNametag;

  @Unique
  private NametagIndicators.Row indicatorRow;

  @Unique
  private boolean reservesIndicatorRow;

  @Unique
  private NametagBars.Look barLook = NametagBars.Look.PLAYER;

  @Override
  public boolean getDrIsNametag() {
    return this.isNametag;
  }

  @Override
  public void setDrIsNametag(boolean isNametag) {
    this.isNametag = isNametag;
  }

  @Override
  public NametagIndicators.Row getDrIndicatorRow() {
    return this.indicatorRow;
  }

  @Override
  public void setDrIndicatorRow(NametagIndicators.Row row) {
    this.indicatorRow = row;
  }

  @Override
  public boolean getDrReservesIndicatorRow() {
    return this.reservesIndicatorRow;
  }

  @Override
  public void setDrReservesIndicatorRow(boolean reserves) {
    this.reservesIndicatorRow = reserves;
  }

  @Override
  public NametagBars.Look getDrBarLook() {
    return this.barLook;
  }

  @Override
  public void setDrBarLook(NametagBars.Look look) {
    this.barLook = look;
  }
}
