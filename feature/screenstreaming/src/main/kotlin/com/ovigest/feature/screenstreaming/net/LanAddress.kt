package com.ovigest.feature.screenstreaming.net

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** Sélection de l'IPv4 LAN (Wi-Fi ou hotspot). Aucune adresse publique n'est jamais exposée. */
object LanAddress {

    data class Iface(
        val name: String,
        val up: Boolean,
        val loopback: Boolean,
        val addresses: List<InetAddress>,
    )

    fun current(): String? = pick(interfaces())

    internal fun interfaces(): List<Iface> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().map {
            Iface(it.name, it.isUp, it.isLoopback, it.inetAddresses.toList())
        }
    } catch (_: Exception) {
        emptyList()
    }

    /** Pur (testé JVM) : préfère wlan ap* (hotspot), sinon toute IPv4 site-local active. */
    internal fun pick(candidates: List<Iface>): String? {
        fun ipv4Lan(i: Iface): InetAddress? =
            if (i.up && !i.loopback) {
                i.addresses.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            } else null

        val sorted = candidates.sortedByDescending {
            it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")
        }
        for (iface in sorted) {
            ipv4Lan(iface)?.let { return it.hostAddress }
        }
        return null
    }
}