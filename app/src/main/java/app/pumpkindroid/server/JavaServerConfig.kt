package app.pumpkindroid.server

import app.pumpkindroid.data.ServerProfile
import java.io.File

/** Writes eula.txt and keeps the handful of server.properties keys the app owns in sync. */
object JavaServerConfig {

    fun ensure(dir: File, profile: ServerProfile) {
        File(dir, "eula.txt").writeText(
            "# Accepted from PumpkinDroid. Starting a Java server means you agree to the Minecraft EULA.\n" +
                "eula=true\n"
        )

        val file = File(dir, "server.properties")
        val properties = LinkedHashMap<String, String>()
        if (file.exists()) {
            file.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
                val index = trimmed.indexOf('=')
                if (index <= 0) return@forEach
                properties[trimmed.substring(0, index).trim()] = trimmed.substring(index + 1)
            }
        }

        properties["server-port"] = profile.port.toString()
        properties["motd"] = profile.motd
        properties["max-players"] = profile.maxPlayers.toString()
        properties["online-mode"] = profile.onlineMode.toString()
        properties["view-distance"] = profile.viewDistance.toString()
        properties["simulation-distance"] = (profile.viewDistance - 2).coerceAtLeast(4).toString()
        properties["enable-command-block"] = "true"
        properties.putIfAbsent("level-name", "world")
        properties.putIfAbsent("gamemode", "survival")
        properties.putIfAbsent("difficulty", "normal")
        properties.putIfAbsent("pvp", "true")
        properties.putIfAbsent("allow-nether", "true")
        properties.putIfAbsent("spawn-protection", "16")
        if (!profile.onlineMode) properties["enforce-secure-profile"] = "false"

        file.writeText(
            buildString {
                properties.forEach { (key, value) ->
                    append(key).append('=').append(escape(value)).append('\n')
                }
            }
        )
    }

    /** Minecraft still reads properties as ISO-8859-1, so non-ASCII needs escaping. */
    private fun escape(value: String): String = buildString {
        value.forEach { char ->
            if (char.code in 0x20..0x7E || char == '\t') {
                append(char)
            } else {
                append("\\u").append(char.code.toString(16).padStart(4, '0'))
            }
        }
    }
}
