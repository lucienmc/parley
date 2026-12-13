package dev.parley.skyblock

import dev.parley.server.PresetProfile
import dev.parley.server.Presets
import dev.parley.server.ServerPreset

/** The preset this mod ships, as Parley reads it. */
object Skyblock {
    val preset: ServerPreset = ServerPreset.read(javaClass.getResource("/parley/servers/skyblock.net.json")!!.readText())
    val profile = PresetProfile(preset)

    fun defaults() = Presets.defaults(listOf(preset))
}
