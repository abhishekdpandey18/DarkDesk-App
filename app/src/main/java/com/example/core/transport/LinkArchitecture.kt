package com.example.core.transport

import com.example.network.DiscoveredHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pillar 3 (Transport): KDE Connect–inspired `LinkProvider` -> `Device` abstraction.
 *
 * Links are prioritized strictly as `USB` (300) > `LAN` (200) > `BLE` (100).
 * Upgrading a `Device`'s active link preserves plugin state and avoids interrupting controls.
 */
enum class LinkType(val label: String, val priority: Int) {
    BLE_WAKE("BLE", 100),
    LAN_MDNS("Wi-Fi", 200),
    USB_ADB("USB", 300)
}

interface LinkProvider {
    val type: LinkType
    val isActive: Boolean
    fun start()
    fun stop()
}

class UsbAdbLinkProvider : LinkProvider {
    override val type: LinkType = LinkType.USB_ADB
    override var isActive: Boolean = false
        private set

    override fun start() { isActive = true }
    override fun stop() { isActive = false }
}

/**
 * Responder-only LAN/mDNS link provider that automatically quiets broadcast discovery
 * chatter once a paired host is actively connected.
 */
class LanLinkProvider : LinkProvider {
    override val type: LinkType = LinkType.LAN_MDNS
    override var isActive: Boolean = false
        private set
    var broadcastChatterMuted: Boolean = false
        private set

    override fun start() {
        isActive = true
        broadcastChatterMuted = false
    }

    fun onPairedHostConnected() {
        broadcastChatterMuted = true
    }

    fun onAllHostsDisconnected() {
        broadcastChatterMuted = false
    }

    override fun stop() {
        isActive = false
        broadcastChatterMuted = false
    }
}

class BleWakeLinkProvider : LinkProvider {
    override val type: LinkType = LinkType.BLE_WAKE
    override var isActive: Boolean = false
        private set

    override fun start() { isActive = true }
    override fun stop() { isActive = false }
}

/**
 * Logical peer device holding the currently highest-priority active link.
 * Seamlessly promotes `BLE` -> `LAN` -> `USB` without clearing negotiated state.
 */
class DarkDeskDevice(
    val deviceId: String,
    val deviceName: String
) {
    private val activeLinks = LinkedHashMap<LinkType, DiscoveredHost>()
    private val _selectedLink = MutableStateFlow<Pair<LinkType, DiscoveredHost>?>(null)
    val selectedLink: StateFlow<Pair<LinkType, DiscoveredHost>?> = _selectedLink.asStateFlow()

    @Synchronized
    fun addOrUpgradeLink(type: LinkType, host: DiscoveredHost): Boolean {
        val prevBest = _selectedLink.value?.first
        activeLinks[type] = host
        val nextBest = activeLinks.entries.maxByOrNull { it.key.priority }
        _selectedLink.value = nextBest?.let { it.key to it.value }
        return nextBest?.key != prevBest
    }

    @Synchronized
    fun removeLink(type: LinkType) {
        activeLinks.remove(type)
        val nextBest = activeLinks.entries.maxByOrNull { it.key.priority }
        _selectedLink.value = nextBest?.let { it.key to it.value }
    }

    fun activeTransportLabel(): String = _selectedLink.value?.first?.label ?: "Offline"
}
