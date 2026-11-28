package com.yourapp.hiddencam.scan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

class AndroidLanScanner(private val context: Context) : LanScanner {
    override fun sweep(): Flow<LanScanResult> = channelFlow {
        val network = localWifiNetwork()
        if (network == null) {
            send(LanScanResult(complete = true, scanPerformed = false, wifiConnected = false,
                message = "Connect to the Wi-Fi network you want to check."))
            return@channelFlow
        }
        val (localIp, prefix, gateway) = network
        val hosts = subnetHosts(localIp, prefix)
        if (hosts.isEmpty()) {
            send(LanScanResult(complete = true, scanPerformed = false,
                message = "The active Wi-Fi subnet could not be enumerated."))
            return@channelFlow
        }

        val discovery = async(Dispatchers.IO) { LanDiscovery.discover(context, localIp) }
        val devices = linkedMapOf<String, LanDevice>()
        val respondingHosts = mutableSetOf<String>()
        send(LanScanResult(message = "Scanning ${hosts.size} hosts while checking local discovery services…"))
        probeHosts(hosts, devices, respondingHosts) { done ->
            trySend(LanScanResult(devices = devices.values.toList(), hostsScanned = done,
                message = "Hosts scanned: $done / ${hosts.size}"))
        }

        val discovered = discovery.await()
        val metadata = discoveredTargets(discovered)
        val additional = metadata.keys.filterNot(hosts.toSet()::contains)
        if (additional.isNotEmpty()) {
            probeHosts(additional, devices, respondingHosts) { done ->
                trySend(LanScanResult(devices = devices.values.toList(), hostsScanned = hosts.size + done,
                    message = "Discovery hosts checked: $done / ${additional.size}"))
            }
        }
        val discoveredExisting = metadata.keys.intersect(hosts.toSet())
        if (discoveredExisting.isNotEmpty()) {
            probeHosts(discoveredExisting.toList(), devices, respondingHosts, metadata) {}
        }

        val isolated = gateway != null && gateway in respondingHosts && respondingHosts.none { it != gateway }
        val largerNetwork = prefix < 24
        val coverageReason = if (largerNetwork) "larger network: only your /24 was scanned" else null
        val finalDevices = devices.values.sortedByDescending { it.score }
        val messages = buildList {
            if (coverageReason != null) add(coverageReason)
            if (isolated) add("Only the Wi-Fi gateway responded; this network may isolate client devices.")
            if (finalDevices.isEmpty()) add("No camera-like devices were identified on this Wi-Fi subnet.")
        }
        send(
            LanScanResult(
                devices = finalDevices,
                hostsScanned = hosts.size + additional.size,
                complete = true,
                message = messages.joinToString("; ").ifEmpty { null },
                networkIsolated = isolated,
                onlyGatewayResponded = isolated,
                wifiConnected = true,
                largerNetwork = largerNetwork,
                coverageReason = coverageReason,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private suspend fun probeHosts(
        hosts: List<String>,
        devices: MutableMap<String, LanDevice>,
        responding: MutableSet<String>,
        metadata: Map<String, DiscoveryClues> = emptyMap(),
        progress: (Int) -> Unit,
    ) {
        val lock = Any()
        val semaphore = Semaphore(64)
        val completed = AtomicInteger()
        coroutineScope {
            hosts.map { host ->
                async(Dispatchers.IO) {
                    currentCoroutineContext().ensureActive()
                    semaphore.withPermit {
                        val clues = metadata[host] ?: DiscoveryClues()
                        val probe = probeHost(host, clues)
                        synchronized(lock) {
                            if (probe.responded) responding += host
                            probe.device?.let { devices[host] = it }
                            progress(completed.incrementAndGet())
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun discoveredTargets(discovery: LanDiscoveryResult): Map<String, DiscoveryClues> =
        buildMap<String, DiscoveryClues> {
        discovery.ssdpHosts.forEach { put(it, DiscoveryClues(camera = it in discovery.cameraHosts)) }
        discovery.nsdHosts.forEach { put(it, getOrDefault(it, DiscoveryClues())) }
        discovery.onvifHosts.forEach { put(it, getOrDefault(it, DiscoveryClues()).copy(onvif = true)) }
        discovery.rtspHosts.forEach { put(it, getOrDefault(it, DiscoveryClues()).copy(rtsp = true)) }
    }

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

    private suspend fun probeHost(host: String, clues: DiscoveryClues): Probe {
        val ports = buildList {
            for (port in PROBE_PORTS) {
                currentCoroutineContext().ensureActive()
                if (isOpen(host, port)) add(port)
            }
        }
        val reachable = ports.isNotEmpty() || runCatching { InetAddress.getByName(host).isReachable(300) }.getOrDefault(false)
        val httpPort = ports.firstOrNull { it in HTTP_PORTS }
        val (title, server) = httpPort?.let { fetchHttpMetadata(host, it) } ?: (null to null)
        val rtspPort = ports.firstOrNull { it == 554 || it == 8554 }
        val rtsp = rtspPort?.let { fetchRtspStatus(host, it) }
        val cameraBanner = CAMERA_PATTERN.containsMatchIn(listOfNotNull(title, server, rtsp).joinToString(" "))
        val score = (if (rtspPort != null || clues.rtsp) 30 else 0) +
            (if (clues.onvif) 30 else 0) +
            (if (cameraBanner || clues.camera) 20 else 0)
        if (score == 0) return Probe(null, reachable)
        val detail = buildList {
            if (rtspPort != null || clues.rtsp) add("RTSP service discovered")
            if (clues.onvif) add("ONVIF discovery reply received")
            if (cameraBanner || clues.camera) add("camera-related banner or SSDP response")
        }.joinToString("; ")
        return Probe(
            LanDevice(
                host = host,
                port = rtspPort ?: httpPort ?: ports.firstOrNull() ?: 0,
                title = title,
                serverHeader = server,
                rtspBanner = rtsp,
                onvif = clues.onvif,
                score = score,
                openPorts = ports,
                detail = detail,
            ),
            reachable || score > 0,
        )
    }

    private fun isOpen(host: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), 300) }
        true
    } catch (_: Exception) {
        false
    }

    private fun fetchHttpMetadata(host: String, port: Int): Pair<String?, String?> {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL("http://$host:$port/").openConnection() as HttpURLConnection
            connection.connectTimeout = 500
            connection.readTimeout = 500
            connection.instanceFollowRedirects = false
            val input = connection.inputStream
            val body = input.use { stream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(1024)
                while (output.size() < MAX_HTTP_BYTES) {
                    val size = stream.read(buffer, 0, minOf(buffer.size, MAX_HTTP_BYTES - output.size()))
                    if (size <= 0) break
                    output.write(buffer, 0, size)
                    if (output.toString(Charsets.UTF_8.name()).contains("</title", true)) break
                }
                output.toString(Charsets.UTF_8.name())
            }
            val title = Regex("<title\\b[^>]*>(.*?)</title\\s*>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(body)?.groupValues?.get(1)?.trim()
            title to connection.getHeaderField("Server")
        } catch (_: Exception) {
            null to null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchRtspStatus(host: String, port: Int): String? = try {
        Socket().use { socket ->
            socket.soTimeout = 500
            socket.connect(InetSocketAddress(host, port), 500)
            socket.getOutputStream().write("OPTIONS rtsp://$host:$port/ RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray())
            socket.getOutputStream().flush()
            socket.getInputStream().bufferedReader().use { reader ->
                buildList {
                    for (lineIndex in 0 until 12) {
                        val line = reader.readLine() ?: break
                        add(line)
                        if (line.isEmpty()) break
                    }
                }.joinToString(" ")
            }
        }
    } catch (_: Exception) {
        null
    }

    private data class DiscoveryClues(val camera: Boolean = false, val onvif: Boolean = false, val rtsp: Boolean = false)
    private data class Probe(val device: LanDevice?, val responded: Boolean)

    private companion object {
        val PROBE_PORTS = listOf(554, 8554, 80, 8080, 8000, 37777, 34567, 53, 443, 62078, 7000)
        val HTTP_PORTS = setOf(80, 8080, 8000)
        const val MAX_HTTP_BYTES = 8 * 1024
        val CAMERA_PATTERN = Regex("camera|ipc|onvif|hikvision|dahua|reolink|dvr|nvr", RegexOption.IGNORE_CASE)
    }
}

internal fun subnetHosts(ip: String, prefix: Int): List<String> {
    val address = InetAddress.getByName(ip)
    require(address is Inet4Address) { "A Wi-Fi IPv4 address is required" }
    val effectivePrefix = prefix.coerceIn(24, 32)
    val value = address.address.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xff) }
    val mask = (0xffff_ffffL shl (32 - effectivePrefix)) and 0xffff_ffffL
    val network = value and mask
    val broadcast = network or (mask xor 0xffff_ffffL)
    return (network + 1 until broadcast).map { host ->
        "${(host shr 24) and 255}.${(host shr 16) and 255}.${(host shr 8) and 255}.${host and 255}"
    }.filterNot { it == ip }
}
