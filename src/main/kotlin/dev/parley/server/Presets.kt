package dev.parley.server

import dev.parley.Parley
import dev.parley.ParleyConfig
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

/**
 * The servers' presets: the mods' own (`parley/servers/<name>.json` in their jars), then the player's
 * (`config/parley/servers/<name>.json`), which take over a mod's of the same name and come first.
 */
object Presets {
    const val FOLDER = "parley/servers"

    /** The player's own, then the mods'. */
    var all: List<PresetProfile> = emptyList()
        private set

    /** The player's own folder of presets. */
    val userDir: Path get() = FabricLoader.getInstance().configDir.resolve(FOLDER)

    fun load() {
        val byName = LinkedHashMap<String, PresetProfile>()
        // the player's first: they win over a mod's of the same name
        read(listOf(userDir to null), byName)
        read(FabricLoader.getInstance().allMods.mapNotNull { m -> m.findPath(FOLDER).orElse(null)?.let { it to m.metadata.name } }, byName)
        all = byName.values.toList()
        if (all.isNotEmpty()) Parley.LOG.info("Server presets: {}", byName.keys.joinToString())
    }

    /** Each folder with the mod it is in, or null for the player's. */
    private fun read(dirs: List<Pair<Path, String?>>, into: MutableMap<String, PresetProfile>) {
        for ((dir, from) in dirs) {
            if (!Files.isDirectory(dir)) continue
            runCatching {
                Files.list(dir).use { files ->
                    for (f in files.sorted()) {
                        val name = f.fileName.toString().removeSuffix(".json")
                        if (!f.fileName.toString().endsWith(".json") || name in into) continue
                        runCatching { into[name] = PresetProfile(ServerPreset.read(Files.readString(f)), name, f, from) }
                            .onFailure { Parley.LOG.warn("Could not read the server preset {}: {}", f, it.toString()) }
                    }
                }
            }.onFailure { Parley.LOG.warn("Could not list {}: {}", dir, it.toString()) }
        }
    }

    /** Parley's settings as the presets want them: their channels, filters and replacements, one after another. */
    fun defaults(presets: List<ServerPreset> = all.map { it.preset }): ParleyConfig = ParleyConfig().apply {
        for (p in presets) {
            val d = p.defaults ?: continue
            if (globalSwitch.isBlank()) d.globalSwitch?.let { globalSwitch = it }
            chatTabs.addAll(d.chatTabs.map { it.copy() })
            chatFilters.addAll(d.chatFilters.map { it.copy() })
            replacements.addAll(d.replacements)
        }
    }

    /**
     * A mod's preset copied into the player's folder, to edit there: the copy takes its place once read again.
     * The copy's path; an existing one is kept as it is.
     */
    fun copyToEdit(p: PresetProfile): Path? = runCatching {
        Files.createDirectories(userDir)
        val to = userDir.resolve(p.name + ".json")
        if (!Files.exists(to)) Files.writeString(to, Files.readString(p.file!!))
        to
    }.onFailure { Parley.LOG.warn("Could not copy the preset {}: {}", p.name, it.toString()) }.getOrNull()

    /**
     * A preset made in game, saved in the player's folder under [name] (made safe as a file's; a taken one gets a
     * number) and read at once. The file written, or null when it could not be.
     */
    fun save(preset: ServerPreset, name: String): Path? = runCatching {
        Files.createDirectories(userDir)
        val base = name.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.').ifEmpty { "server" }
        var file = userDir.resolve("$base.json")
        var n = 2
        while (Files.exists(file)) file = userDir.resolve("$base-${n++}.json")
        Files.writeString(file, ServerPreset.write(preset))
        load()
        file
    }.onFailure { Parley.LOG.warn("Could not save the preset {}: {}", name, it.toString()) }.getOrNull()

    /** Whether any preset has settings of its own to start from. */
    fun hasDefaults(): Boolean = all.any { it.preset.defaults != null }
}
