package com.twoandahalfdevs.dr_improvement.client

import net.fabricmc.loader.api.FabricLoader
import net.irisshaders.iris.api.v0.IrisApi

// Iris is optional, so its API is only touched once it's known to be loaded
object ShaderPacks {
  private val IRIS_LOADED = FabricLoader.getInstance().isModLoaded("iris")

  // A shader pack draws the world with its own programs, which Iris swaps in only for the pipelines it knows. Those
  // also write what the pack keeps for each pixel besides its colour. The mod's own shaders don't, so the pack's
  // lighting passes treat what they draw as whatever is behind it.
  fun inUse(): Boolean = IRIS_LOADED && IrisApi.getInstance().isShaderPackInUse
}
