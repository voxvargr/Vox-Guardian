package com.voxguardian.app

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

/** Raw local neighbor evidence. The repository must pseudonymize MACs before retention/export. */
data class NeighborMapping(val ip: String, val mac: String, val interfaceName: String, val state: String)

/** Parses one bounded, fixed `ip neigh show` snapshot. This never resolves hostnames or executes text. */
internal object NeighborParser {
    const val MAX_INPUT_BYTES = 65_536
    const val MAX_LINES = 512
    private val allowedStates = setOf("REACHABLE", "STALE", "DELAY", "PROBE", "PERMANENT")
    private val allowedFlags = setOf("router", "extern_learn", "offload", "managed", "use")
    private val interfacePattern = Regex("[A-Za-z0-9_.:-]{1,32}")
    private val macPattern = Regex("(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")
    private val ipv4Pattern = Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")
    private val ipv6Pattern = Regex("[0-9a-fA-F:]{2,39}")

    /** Oversized/truncated snapshots fail closed instead of producing a misleading partial inventory. */
    fun parse(output: String): List<NeighborMapping> {
        require(output.length <= MAX_INPUT_BYTES && output.toByteArray(Charsets.UTF_8).size <= MAX_INPUT_BYTES) { "Neighbor snapshot exceeds 64 KiB" }
        val lines = output.lineSequence().toList()
        require(lines.size <= MAX_LINES + if (output.endsWith('\n')) 1 else 0) { "Neighbor snapshot exceeds 512 lines" }
        val byInterfaceAndIp = linkedMapOf<Pair<String, String>, NeighborMapping>()
        val ambiguous = mutableSetOf<Pair<String, String>>()
        for (line in lines.take(MAX_LINES)) {
            if (line.isBlank() || line.length > 512 || line.any { it.isISOControl() && it != '\t' }) continue
            val tokens = line.trim().split(Regex("\\s+"))
            if (tokens.size !in 6..11 || tokens[1] != "dev" || tokens[3] != "lladdr") continue
            val ip = normalizeNumericIp(tokens[0]) ?: continue
            val iface = tokens[2].takeIf { interfacePattern.matches(it) } ?: continue
            val mac = tokens[4].takeIf { macPattern.matches(it) }?.lowercase(Locale.ROOT) ?: continue
            val octets = mac.split(':').map { it.toInt(16) }
            if (octets.all { it == 0 } || octets.all { it == 255 } || octets[0] and 1 != 0) continue
            val tail = tokens.drop(5)
            val states = tail.filter { it in allowedStates }
            if (states.size != 1 || tail.any { it !in allowedStates && it !in allowedFlags }) continue
            val mapping = NeighborMapping(ip, mac, iface, states.single())
            val key = iface to ip
            val previous = byInterfaceAndIp[key]
            if (previous != null && previous.mac != mac) ambiguous += key
            else byInterfaceAndIp[key] = mapping
        }
        return byInterfaceAndIp.filterKeys { it !in ambiguous }.values.toList()
    }

    private fun normalizeNumericIp(text: String): String? {
        if (ipv4Pattern.matches(text)) {
            val parts = text.split('.')
            // Leading zeros and abbreviated/octal forms are intentionally not accepted.
            if (parts.any { it.toIntOrNull() !in 0..255 || (it.length > 1 && it.startsWith('0')) }) return null
            val address = runCatching { InetAddress.getByName(text) }.getOrNull() as? Inet4Address ?: return null
            return address.hostAddress
        }
        // Requiring multiple colons and a hex-only alphabet prevents names, scope IDs, URLs,
        // IPv4 abbreviations and Java's hostname fallback from ever reaching getByName.
        if (!ipv6Pattern.matches(text) || text.count { it == ':' } < 2 || text.contains(":::")) return null
        val address = runCatching { InetAddress.getByName(text) }.getOrNull() as? Inet6Address ?: return null
        return address.hostAddress?.substringBefore('%')?.lowercase(Locale.ROOT)
    }
}
