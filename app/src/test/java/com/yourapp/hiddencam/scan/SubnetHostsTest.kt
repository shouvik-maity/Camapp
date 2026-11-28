package com.yourapp.hiddencam.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubnetHostsTest {
    @Test
    fun scansOnlyPhone24ForStandardAndLargerPrefixes() {
        listOf(24, 23, 16).forEach { prefix ->
            val hosts = subnetHosts("192.168.1.23", prefix)
            assertEquals(253, hosts.size)
            assertTrue(hosts.contains("192.168.1.1"))
            assertTrue(hosts.contains("192.168.1.254"))
            assertFalse(hosts.contains("192.168.1.23"))
            assertFalse(hosts.contains("192.168.0.1"))
        }
    }

    @Test
    fun preservesSmallerNetworkPrefix() {
        assertEquals(listOf("192.168.1.2"), subnetHosts("192.168.1.1", 30))
    }
}
