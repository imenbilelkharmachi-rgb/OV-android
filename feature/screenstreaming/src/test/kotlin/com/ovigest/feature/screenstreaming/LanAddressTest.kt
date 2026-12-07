package com.ovigest.feature.screenstreaming

import com.ovigest.feature.screenstreaming.net.LanAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class LanAddressTest {

    private fun iface(name: String, up: Boolean = true, loopback: Boolean = false, vararg ips: String) =
        LanAddress.Iface(name, up, loopback, ips.map { InetAddress.getByName(it) })

    @Test fun prefersWifiOverEthernet() {
        val picked = LanAddress.pick(
            listOf(iface("eth0", ips = "192.168.1.20"), iface("wlan0", ips = "192.168.1.10")),
        )
        assertEquals("192.168.1.10", picked)
    }

    @Test fun supportsHotspotInterfaces() {
        assertEquals("192.168.43.1", LanAddress.pick(listOf(iface("ap0", ips = "192.168.43.1"))))
        assertEquals("192.168.43.1", LanAddress.pick(listOf(iface("swlan0", ips = "192.168.43.1"))))
    }

    @Test fun skipsDownLoopbackIpv6LinkLocalAndPublic() {
        assertNull(LanAddress.pick(listOf(iface("wlan0", up = false, ips = "192.168.1.10"))))
        assertNull(LanAddress.pick(listOf(iface("lo", loopback = true, ips = "127.0.0.1"))))
        assertNull(LanAddress.pick(listOf(iface("wlan0", ips = "fe80::1"))))
        assertNull(LanAddress.pick(listOf(iface("wlan0", ips = "169.254.10.20"))))
        assertNull(LanAddress.pick(listOf(iface("rmnet0", ips = "8.8.8.8"))))
        assertNull(LanAddress.pick(emptyList()))
    }

    @Test fun fallback_anySiteLocalInterface() {
        assertEquals("10.0.0.5", LanAddress.pick(listOf(iface("rndis0", ips = "10.0.0.5"))))
    }
}