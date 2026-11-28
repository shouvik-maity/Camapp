package com.yourapp.hiddencam.scan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class LanDiscoveryResult(
    val ssdpHosts: Set<String>,
    val nsdHosts: Set<String>,
    val onvifHosts: Set<String>,
    val cameraHosts: Set<String>,
    val rtspHosts: Set<String>,
)

object LanDiscovery {
    private val cameraPattern = Regex(
        "camera|ipc|onvif|hikvision|dahua|reolink|dvr|nvr",
        RegexOption.IGNORE_CASE,
    )

    suspend fun discover(context: Context, localIp: String): LanDiscoveryResult =
        withContext(Dispatchers.IO) {
            val wifiManager = context.getSystemService(WifiManager::class.java)
            val multicastLock = wifiManager?.createMulticastLock("hiddenCamLanDiscovery")
            try {
                multicastLock?.setReferenceCounted(false)
                multicastLock?.acquire()
                val localAddress = InetAddress.getByName(localIp)
                val ssdp = udpDiscovery(localAddress, 1900, "239.255.255.250", ssdpRequest)
                val onvif = udpDiscovery(localAddress, 3702, "239.255.255.250", onvifRequest)
                    .filter { it.text.contains("ProbeMatches", true) || it.text.contains("onvif", true) }
                    .map { it.host }.toSet()
                val nsd = discoverNsd(context)
                LanDiscoveryResult(
                    ssdpHosts = ssdp.map { it.host }.toSet(),
                    nsdHosts = nsd.hosts,
                    onvifHosts = onvif,
                    cameraHosts = ssdp.filter { cameraPattern.containsMatchIn(it.text) }.map { it.host }.toSet(),
                    rtspHosts = nsd.rtspHosts,
                )
            } finally {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }

    private fun udpDiscovery(
        localAddress: InetAddress,
        port: Int,
        group: String,
        request: String,
    ): List<SsdpReply> {
        val replies = mutableListOf<SsdpReply>()
        try {
            MulticastSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(0))
                NetworkInterface.getByInetAddress(localAddress)?.let(socket::setNetworkInterface)
                socket.soTimeout = 2_000
                val destination = InetSocketAddress(InetAddress.getByName(group), port)
                val payload = request.toByteArray()
                socket.send(java.net.DatagramPacket(payload, payload.size, destination))
                val until = System.currentTimeMillis() + 2_000
                while (System.currentTimeMillis() < until) {
                    val buffer = ByteArray(4096)
                    val packet = java.net.DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        break
                    }
                    val text = packet.data.decodeToString(0, packet.length)
                    val host = Regex("(?im)^location:\\s*([^\\r\\n]+)")
                        .find(text)?.groupValues?.get(1)?.let { runCatching { URL(it).host }.getOrNull() }
                        ?: packet.address.hostAddress
                    if (host != null) replies += SsdpReply(host, text)
                }
            }
        } catch (_: Exception) {
            return replies
        }
        return replies
    }

    private suspend fun discoverNsd(context: Context): NsdDiscovery {
        val manager = context.getSystemService(NsdManager::class.java) ?: return NsdDiscovery()
        val hosts = ConcurrentHashMap.newKeySet<String>()
        val rtspHosts = ConcurrentHashMap.newKeySet<String>()
        listOf("_rtsp._tcp.", "_http._tcp.").forEach { serviceType ->
            val listener = nsdListener(manager, serviceType == "_rtsp._tcp.", hosts, rtspHosts)
            try {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                delay(2_000)
                manager.stopServiceDiscovery(listener)
            } catch (_: IllegalArgumentException) {
                Unit
            }
        }
        return NsdDiscovery(hosts, rtspHosts)
    }

    private fun nsdListener(
        manager: NsdManager,
        isRtsp: Boolean,
        hosts: MutableSet<String>,
        rtspHosts: MutableSet<String>,
    ) = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onServiceLost(service: NsdServiceInfo) = Unit
        override fun onServiceFound(service: NsdServiceInfo) {
            manager.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceResolved(info: NsdServiceInfo) {
                    info.host?.hostAddress?.let { host ->
                        hosts.add(host)
                        if (isRtsp) rtspHosts.add(host)
                    }
                }
            })
        }
    }

    private data class SsdpReply(val host: String, val text: String)
    private data class NsdDiscovery(val hosts: Set<String> = emptySet(), val rtspHosts: Set<String> = emptySet())

    private val ssdpRequest = """
        M-SEARCH * HTTP/1.1
        HOST: 239.255.255.250:1900
        MAN: "ssdp:discover"
        MX: 2
        ST: ssdp:all

    """.trimIndent().replace("\n", "\r\n")

    private val onvifRequest = """
        <?xml version="1.0" encoding="UTF-8"?>
        <e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
        <e:Header><w:MessageID>uuid:8f3c</w:MessageID><w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To><w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>
        <e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>
    """.trimIndent()
}
