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
)

object LanDiscovery {
    suspend fun discover(context: Context, localIp: String): LanDiscoveryResult = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(WifiManager::class.java)
        val lock = manager?.createMulticastLock("hiddenCamLanDiscovery")
        try {
            lock?.setReferenceCounted(false)
            lock?.acquire()
            val localAddress = InetAddress.getByName(localIp)
            val ssdp = udpDiscovery(localAddress, 1900, "239.255.255.250", ssdpRequest)
            val onvif = udpDiscovery(localAddress, 3702, "239.255.255.250", onvifRequest)
                .filter { it.second }.map { it.first }.toSet()
            val nsd = discoverNsd(context)
            LanDiscoveryResult(ssdp.map { it.first }.toSet(), nsd, onvif)
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
    }

    private fun udpDiscovery(
        localAddress: InetAddress,
        port: Int,
        group: String,
        request: String,
    ): List<Pair<String, Boolean>> {
        val replies = mutableListOf<Pair<String, Boolean>>()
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
                    val host = if (port == 1900) {
                        Regex("(?im)^location:\\s*([^\\r\\n]+)").find(text)?.groupValues?.get(1)
                            ?.let { runCatching { URL(it).host }.getOrNull() }
                            ?: packet.address.hostAddress
                    } else {
                        packet.address.hostAddress
                    }
                    val onvifReply = port == 3702 &&
                        (text.contains("ProbeMatches", ignoreCase = true) ||
                            text.contains("onvif", ignoreCase = true))
                    if (host != null && (port != 3702 || onvifReply)) replies += host to onvifReply
                }
            }
        } catch (_: Exception) {
            return replies
        }
        return replies
    }

    private suspend fun discoverNsd(context: Context): Set<String> {
        val manager = context.getSystemService(NsdManager::class.java) ?: return emptySet()
        val hosts = ConcurrentHashMap.newKeySet<String>()
        listOf("_rtsp._tcp.", "_http._tcp.").forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(type: String) = Unit
                override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
                override fun onDiscoveryStopped(type: String) = Unit
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    manager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            info.host?.hostAddress?.let(hosts::add)
                        }
                    })
                }
            }
            try {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                delay(2_000)
                manager.stopServiceDiscovery(listener)
            } catch (_: IllegalArgumentException) {
                Unit
            }
        }
        return hosts
    }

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
