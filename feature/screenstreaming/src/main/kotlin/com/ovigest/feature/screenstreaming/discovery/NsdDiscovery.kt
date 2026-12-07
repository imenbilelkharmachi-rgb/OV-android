package com.ovigest.feature.screenstreaming.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.ovigest.feature.screenstreaming.DiscoveredDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** NSD : annonce la session + découvre les autres diffusions OVIGEST du réseau (informationnel). */
class NsdDiscovery(context: Context) {

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices: StateFlow<List<DiscoveredDevice>> = _devices.asStateFlow()

    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var registeredName: String? = null

    private val lock = Any()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private val seen = mutableSetOf<String>()
    private var resolving = false

    fun register(port: Int) {
        if (nsd == null || registration != null) return
        val info = NsdServiceInfo().apply {
            serviceName = "OVIGEST"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { registeredName = info.serviceName }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { registration = null }
            override fun onServiceUnregistered(info: NsdServiceInfo) { registration = null }
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registration = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { registration = null }
    }

    fun startDiscovery() {
        if (nsd == null || discovery != null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { discovery = null }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == registeredName) return
                synchronized(lock) {
                    if (seen.add(info.serviceName)) {
                        pending.addLast(info)
                        resolveNextLocked()
                    }
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                synchronized(lock) { seen.remove(info.serviceName) }
                _devices.update { list -> list.filterNot { it.name == info.serviceName } }
            }
        }
        discovery = listener
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { discovery = null }
    }

    /** Un seul resolve à la fois (contrainte NsdManager), file d'attente synchronisée. */
    private fun resolveNextLocked() {
        if (resolving || pending.isEmpty() || nsd == null) return
        resolving = true
        val info = pending.removeFirst()
        val listener = object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                val host = resolved.host?.hostAddress
                if (host != null) {
                    val device = DiscoveredDevice(resolved.serviceName, host, resolved.port)
                    _devices.update { list -> list.filterNot { it.name == device.name } + device }
                }
                synchronized(lock) { resolving = false; resolveNextLocked() }
            }
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                synchronized(lock) { seen.remove(info.serviceName); resolving = false; resolveNextLocked() }
            }
        }
        runCatching { nsd.resolveService(info, listener) }
            .onFailure { synchronized(lock) { resolving = false } }
    }

    fun stop() {
        registration?.let { runCatching { nsd?.unregisterService(it) } }
        registration = null
        registeredName = null
        discovery?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        discovery = null
        synchronized(lock) { pending.clear(); seen.clear() }
        _devices.value = emptyList()
    }

    companion object {
        const val SERVICE_TYPE = "_ovigest._tcp."
    }
}