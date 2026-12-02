package app.pumpkindroid.server

import app.pumpkindroid.data.ServerProfile
import java.io.File

/**
 * Reads and patches Pumpkin's `pumpkin.toml`.
 *
 * The first boot writes a minimal template; Pumpkin itself merges missing keys with its defaults
 * and writes the complete file back. Later edits only touch the keys the app owns, so hand edits to
 * everything else survive.
 */
object PumpkinConfig {

    fun ensure(dir: File, profile: ServerProfile) {
        val file = File(dir, "pumpkin.toml")
        if (!file.exists()) {
            file.writeText(template(profile))
            return
        }
        runCatching {
            var text = file.readText()
            text = setValue(text, "networking.java", "enabled", "true")
            text = setValue(text, "networking.java", "address", quote("0.0.0.0:${profile.port}"))
            text = setValue(text, "networking.java", "online_mode", profile.onlineMode.toString())
            text = setValue(text, "networking.java", "max_players", profile.maxPlayers.toString())
            text = setValue(text, "networking.java", "motd", quote(profile.motd))
            text = setValue(text, "networking.java", "view_distance", profile.viewDistance.coerceIn(2, 32).toString())
            text = setValue(
                text,
                "networking.java",
                "simulation_distance",
                (profile.viewDistance - 2).coerceIn(2, 32).toString(),
            )
            text = setValue(text, "networking.bedrock", "enabled", "false")
            file.writeText(text)
        }
    }

    private fun template(profile: ServerProfile): String = buildString {
        appendLine("default_level_name = \"world\"")
        appendLine()
        appendLine("[networking.java]")
        appendLine("enabled = true")
        appendLine("address = \"0.0.0.0:${profile.port}\"")
        appendLine("online_mode = ${profile.onlineMode}")
        appendLine("max_players = ${profile.maxPlayers}")
        appendLine("motd = ${quote(profile.motd)}")
        appendLine("view_distance = ${profile.viewDistance.coerceIn(2, 32)}")
        appendLine("simulation_distance = ${(profile.viewDistance - 2).coerceIn(2, 32)}")
        appendLine()
        appendLine("[networking.bedrock]")
        appendLine("enabled = false")
    }

    /** Replaces `key` inside `[section]`, appending it when the section or key is missing. */
    private fun setValue(text: String, section: String, key: String, value: String): String {
        val lines = text.lines().toMutableList()
        val header = "[$section]"
        var start = -1
        var end = lines.size
        for (index in lines.indices) {
            val trimmed = lines[index].trim()
            if (trimmed == header) {
                start = index
                continue
            }
            if (start >= 0 && trimmed.startsWith("[") && trimmed.endsWith("]")) {
                end = index
                break
            }
        }

        if (start < 0) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add(header)
            lines.add("$key = $value")
            return lines.joinToString("\n")
        }

        for (index in (start + 1) until end) {
            if (isKeyLine(lines[index], key)) {
                lines[index] = "$key = $value"
                return lines.joinToString("\n")
            }
        }

        lines.add(end, "$key = $value")
        return lines.joinToString("\n")
    }

    private fun isKeyLine(line: String, key: String): Boolean {
        val trimmed = line.trimStart()
        if (!trimmed.startsWith(key)) return false
        val rest = trimmed.substring(key.length)
        return rest.isEmpty() || rest.first() == '=' || rest.first().isWhitespace()
    }

    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
