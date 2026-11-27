package com.voxguardian.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress

data class LanHost(val address: String, val services: List<Int>)

/** Invoke only after explicit authorization for the current Wi-Fi. No broadcast, packet capture or remote endpoint. */
object LanDiscovery {
    suspend fun discover(context: Context, onProgress: (String) -> Unit = {}): List<LanHost> = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val network = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            ?: error("Connect to the Wi-Fi network you are authorized to inspect")
        val links = cm.getLinkProperties(network) ?: error("Wi-Fi link details are unavailable")
        val link = links.linkAddresses.firstOrNull { it.address is Inet4Address } ?: error("Only bounded IPv4 inventory is currently supported")
        require(link.prefixLength in 24..30) { "Only local subnets of /24 through /30 are supported to bound scan traffic" }
        val bytes = link.address.address
        val ip = bytes.fold(0L) { a, b -> (a shl 8) or (b.toLong() and 255) }
        val mask = (0xffffffffL shl (32 - link.prefixLength)) and 0xffffffffL
        val first = ip and mask
        val last = first or (mask xor 0xffffffffL)
        val semaphore = Semaphore(12)
        onProgress("Inspecting authorized Wi-Fi subnet; TCP 80/443 only, maximum 254 hosts")
        val hosts = withTimeout(30_000) {
            coroutineScope {
                (first + 1 until last).filter { it != ip }.map { value -> async {
                    semaphore.withPermit {
                        ensureActive()
                        require(cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) { "Wi-Fi changed; scan stopped" }
                        val target = InetAddress.getByAddress(byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte()))
                        val open = listOf(80, 443).filter { port ->
                            try { network.socketFactory.createSocket().use { socket -> socket.connect(InetSocketAddress(target, port), 350) }; true }
                            catch (_: Exception) { false }
                        }
                        if (open.isEmpty()) null else LanHost(target.hostAddress!!, open)
                    }
                } }.awaitAll().filterNotNull()
            }
        }
        onProgress("Inventory finished: ${hosts.size} responding hosts. Silent hosts and other services are not covered.")
        hosts
    }
}
