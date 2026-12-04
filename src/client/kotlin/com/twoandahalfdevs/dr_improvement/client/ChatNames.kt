package com.twoandahalfdevs.dr_improvement.client

// DR's chat lines name a player with whatever it puts before the name, like a guild tag or rank
object ChatNames {
  // Whether [chatName] is [playerName]'s, and not a longer name that ends the same way
  fun names(chatName: String, playerName: String): Boolean {
    if (!chatName.endsWith(playerName)) return false
    val before = chatName.getOrNull(chatName.length - playerName.length - 1) ?: return true
    return !before.isLetterOrDigit() && before != '_'
  }
}
