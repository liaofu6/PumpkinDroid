package app.pumpkindroid.net

import java.net.Inet4Address
import java.net.NetworkInterface

/** Finds the phone's LAN address so the UI can show what players should type. */
object NetInfo {

    fun localIpv4(): String? = runCatching {
        val candidates = mutableListOf<Pair<String, String>>()
        for (nif in NetworkInterface.getNetworkInterfaces()) {
            if (!nif.isUp || nif.isLoopback) continue
            for (address in nif.inetAddresses) {
                if (address is Inet4Address && address.isSiteLocalAddress) {
                    address.hostAddress?.let { candidates += nif.name to it }
                }
            }
        }
        candidates.firstOrNull { it.first.startsWith("wlan") }?.second
            ?: candidates.firstOrNull { it.first.startsWith("ap") }?.second
            ?: candidates.firstOrNull()?.second
    }.getOrNull()
}
