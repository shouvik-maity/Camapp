package com.yourapp.hiddencam.scan

import java.net.Inet4Address
import java.net.InetAddress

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
