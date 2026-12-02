package app.pumpkindroid.net

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

/** Minimal Minecraft Java Edition Server List Ping, used for the live player count. */
object StatusPing {

    data class Result(
        val online: Int,
        val max: Int,
        val version: String,
        val motd: String,
    )

    fun ping(port: Int, host: String = "127.0.0.1", timeoutMs: Int = 2500): Result? = runCatching {
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            val output = DataOutputStream(socket.getOutputStream())
            val input = DataInputStream(socket.getInputStream())

            val handshake = ByteArrayOutputStream()
            val handshakeOut = DataOutputStream(handshake)
            writeVarInt(handshakeOut, 0x00)
            writeVarInt(handshakeOut, PROTOCOL)
            writeString(handshakeOut, host)
            handshakeOut.writeShort(port)
            writeVarInt(handshakeOut, 1)
            writeVarInt(output, handshake.size())
            output.write(handshake.toByteArray())

            writeVarInt(output, 1)
            writeVarInt(output, 0x00)
            output.flush()

            readVarInt(input)
            val packetId = readVarInt(input)
            if (packetId != 0x00) return null
            val json = JSONObject(readString(input))
            val players = json.optJSONObject("players")
            val version = json.optJSONObject("version")
            Result(
                online = players?.optInt("online") ?: 0,
                max = players?.optInt("max") ?: 0,
                version = version?.optString("name").orEmpty(),
                motd = motdText(json.opt("description")),
            )
        }
    }.getOrNull()

    private fun motdText(value: Any?): String = when (value) {
        is String -> value
        is JSONObject -> {
            val extra = value.optJSONArray("extra")
            buildString {
                value.optString("text").let(::append)
                if (extra != null) {
                    for (index in 0 until extra.length()) {
                        append(extra.optJSONObject(index)?.optString("text").orEmpty())
                    }
                }
            }
        }
        else -> ""
    }

    private fun writeVarInt(out: DataOutputStream, value: Int) {
        var remaining = value
        while (true) {
            if (remaining and 0x7F.inv() == 0) {
                out.writeByte(remaining)
                return
            }
            out.writeByte((remaining and 0x7F) or 0x80)
            remaining = remaining ushr 7
        }
    }

    private fun readVarInt(input: DataInputStream): Int {
        var result = 0
        var shift = 0
        while (true) {
            val byte = input.readUnsignedByte()
            result = result or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
            if (shift > 35) error("VarInt too large")
        }
    }

    private fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeVarInt(out, bytes.size)
        out.write(bytes)
    }

    private fun readString(input: DataInputStream): String {
        val length = readVarInt(input)
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private const val PROTOCOL = 767
}
