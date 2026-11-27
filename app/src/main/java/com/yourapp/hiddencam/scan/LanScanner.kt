package com.yourapp.hiddencam.scan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.yourapp.hiddencam.data.OuiDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

class AndroidLanScanner(
    private val context: Context,
) : LanScanner {
    override fun sweep(): Flow<LanScanResult> = channelFlow {
        OuiDatabase.load(context.assets)
        val network = localWifiNetwork()
        if (network == null) {
            send(LanScanResult(complete = true, scanPerformed = false, message = "Connect to the Wi‑Fi network you want to check."))
            return@channelFlow
        }
        val (localIp, prefix, gateway) = network
        val hosts = subnetHosts(localIp, prefix)
        if (hosts.isEmpty()) {
            send(LanScanResult(complete = true, scanPerformed = false, message = "The active Wi‑Fi subnet could not be enumerated."))
            return@channelFlow
        }

        val discovery = LanDiscovery.discover(context, localIp)
        val devices = mutableListOf<LanDevice>()
        val respondingHosts = mutableSetOf<String>()
        val lock = Any()
        val semaphore = Semaphore(64)
        val completedHosts = AtomicInteger()
        send(LanScanResult(message = "Scanning ${hosts.size} hosts…"))
        coroutineScope {
            hosts.map { host ->
                async(Dispatchers.IO) {
                    currentCoroutineContext().ensureActive()
                    semaphore.withPermit {
                        val probe = probeHost(host, discovery.onvifHosts.contains(host))
                        synchronized(lock) {
                            if (probe.responded) respondingHosts += host
                            probe.device?.let(devices::add)
                            val done = completedHosts.incrementAndGet()
                            trySend(
                                LanScanResult(
                                    devices = devices.toList(),
                                    hostsScanned = done,
                                    message = "Hosts scanned: $done / ${hosts.size}",
                                ),
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        val networkIsolated = gateway != null &&
            gateway in respondingHosts &&
            respondingHosts.none { it != gateway }
        val note = if (networkIsolated) {
            "Only the Wi‑Fi gateway responded; this network may isolate client devices."
        } else {
            null
        }
        send(
            LanScanResult(
                devices = devices.sortedByDescending { it.score },
                hostsScanned = hosts.size,
                complete = true,
                message = note ?: if (devices.isEmpty()) "No camera-like devices were identified on this Wi‑Fi subnet." else null,
                networkIsolated = networkIsolated,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun localWifiNetwork(): Triple<String, Int, String?>? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val active = connectivity.activeNetwork ?: return null
        if (connectivity.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
        val properties = connectivity.getLinkProperties(active) ?: return null
        val address = properties.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return null
        val ip = address.address.hostAddress ?: return null
        val gateway = properties.routes.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress
        return Triple(ip, address.prefixLength, gateway)
    }

    private fun subnetHosts(ip: String, prefix: Int): List<String> {
        val bytes = InetAddress.getByName(ip).address
        val ipValue = bytes.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xff) }
        val mask = if (prefix == 0) 0L else (0xffff_ffffL shl (32 - prefix)) and 0xffff_ffffL
        val network = ipValue and mask
        val broadcast = network or (mask xor 0xffff_ffffL)
        val start = network + 1
        val end = broadcast - 1
        return (start..end).take(254).map { value ->
            "${(value shr 24) and 255}.${(value shr 16) and 255}.${(value shr 8) and 255}.${value and 255}"
        }.filter { it != ip }
    }

    private suspend fun probeHost(host: String, onvif: Boolean): Probe {
        val ports = buildList {
            for (port in listOf(554, 8554, 80, 8080, 8000, 37777, 34567)) {
                currentCoroutineContext().ensureActive()
                if (isOpen(host, port)) add(port)
            }
        }
        currentCoroutineContext().ensureActive()
        val pingResponded = try {
            InetAddress.getByName(host).isReachable(300)
        } catch (_: Exception) {
            false
        }
        if (ports.isEmpty()) return Probe(null, pingResponded)

        val httpPort = ports.firstOrNull { it == 80 || it == 8080 }
        val (title, server) = httpPort?.let { fetchHttpMetadata(host, it) } ?: (null to null)
        val rtspPort = ports.firstOrNull { it == 554 || it == 8554 }
        val rtsp = rtspPort?.let { fetchRtspStatus(host, it) }
        val cameraClue = Regex("camera|ipc|dvr|nvr|hikvision|dahua|reolink|onvif", RegexOption.IGNORE_CASE)
            .containsMatchIn(listOfNotNull(title, server).joinToString(" "))
        val vendor = OuiDatabase.lookupVendor(macForHost(host))
        val score = (if (rtspPort != null) 35 else 0) +
            (if (onvif) 30 else 0) +
            (if (cameraClue) 20 else 0) +
            (if (vendor != null) 15 else 0)
        val cappedScore = score.coerceAtMost(60)
        if (cappedScore < 20) return Probe(null, true)
        val reasons = buildList {
            if (rtspPort != null) add("RTSP port $rtspPort is open")
            if (onvif) add("ONVIF discovery reply received")
            if (cameraClue) add("camera-related HTTP/RTSP banner")
            if (vendor != null) add("registered vendor: $vendor")
        }
        return Probe(
            LanDevice(
                host = host,
                port = ports.first(),
                title = title,
                serverHeader = server,
                rtspBanner = rtsp,
                onvif = onvif,
                score = cappedScore,
                openPorts = ports,
                detail = reasons.joinToString("; "),
            ),
            true,
        )
    }

    private fun macForHost(host: String): String? =
        try {
            File("/proc/net/arp").useLines { lines ->
                lines.drop(1).firstOrNull { it.trim().startsWith("$host ") }
                    ?.trim()?.split(Regex("\\s+"))?.getOrNull(3)
            }
        } catch (_: Exception) {
            null
        }

    private fun isOpen(host: String, port: Int): Boolean =
        try {
            Socket().use { socket -> socket.connect(InetSocketAddress(host, port), 300) }
            true
        } catch (_: Exception) {
            false
        }

    private fun fetchHttpMetadata(host: String, port: Int): Pair<String?, String?> {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL("http://$host:$port/").openConnection() as HttpURLConnection
            connection.connectTimeout = 300
            connection.readTimeout = 300
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            val body = try {
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8 * 1024)
                    val count = input.read(buffer)
                    if (count > 0) buffer.decodeToString(0, count) else ""
                }
            } catch (_: Exception) {
                ""
            }
            val title = Regex("<title\\b[^>]*>(.*?)</title\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(body)?.groupValues?.getOrNull(1)?.trim()
            val server = connection.getHeaderField("Server")
            title to server
        } catch (_: Exception) {
            null to null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchRtspStatus(host: String, port: Int): String? =
        try {
            Socket().use { socket ->
                socket.soTimeout = 300
                socket.connect(InetSocketAddress(host, port), 300)
                socket.getOutputStream().write(
                    "OPTIONS rtsp://$host:554/ RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray(),
                )
                socket.getOutputStream().flush()
                socket.getInputStream().bufferedReader().readLine()
            }
        } catch (_: Exception) {
            null
        }

    private data class Probe(val device: LanDevice?, val responded: Boolean)
}
