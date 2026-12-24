package com.example.core.plugin

import com.example.core.protocol.ProtocolCapabilities

/**
 * Pillar 4 (Plugin Registry): Role-gated capability negotiation inspired by `kdeconnect-kde`.
 *
 * A plugin activates only when:
 * 1. The connected peer's [DeviceRole] meets or exceeds `minimumRole`.
 * 2. Both peers advertise intersecting incoming/outgoing capabilities.
 */
enum class DeviceRole(val privilegeLevel: Int) {
    GUEST(1),
    VIEWER(2),
    STANDARD(3),
    ADMIN(4)
}

interface DarkDeskPlugin {
    val pluginId: String
    val incomingCapabilities: List<String>
    val outgoingCapabilities: List<String>
    val minimumRole: DeviceRole
}

data class PluginDescriptor(
    override val pluginId: String,
    override val incomingCapabilities: List<String>,
    override val outgoingCapabilities: List<String>,
    override val minimumRole: DeviceRole
) : DarkDeskPlugin

class DarkDeskPluginRegistry(
    private val plugins: List<DarkDeskPlugin> = defaultPlugins()
) {
    /**
     * Returns only the plugins permitted by [peerRole] and negotiated by both peers.
     */
    fun negotiateActivePlugins(
        peerRole: DeviceRole,
        peerIncomingCapabilities: Collection<String>,
        peerOutgoingCapabilities: Collection<String>
    ): List<DarkDeskPlugin> {
        return plugins.filter { plugin ->
            if (peerRole.privilegeLevel < plugin.minimumRole.privilegeLevel) return@filter false
            val sendMatch = ProtocolCapabilities.intersect(
                plugin.outgoingCapabilities,
                peerIncomingCapabilities
            ).isNotEmpty()
            val recvMatch = ProtocolCapabilities.intersect(
                plugin.incomingCapabilities,
                peerOutgoingCapabilities
            ).isNotEmpty()
            sendMatch || recvMatch
        }
    }

    companion object {
        fun defaultPlugins(): List<DarkDeskPlugin> = listOf(
            PluginDescriptor(
                pluginId = "command-deck",
                incomingCapabilities = listOf("darkdesk.command_deck.output"),
                outgoingCapabilities = listOf("darkdesk.command_deck.exec"),
                minimumRole = DeviceRole.STANDARD
            ),
            PluginDescriptor(
                pluginId = "shade-deck",
                incomingCapabilities = listOf("darkdesk.shade_deck.sync"),
                outgoingCapabilities = listOf("darkdesk.shade_deck.sync"),
                minimumRole = DeviceRole.STANDARD
            ),
            PluginDescriptor(
                pluginId = "companion",
                incomingCapabilities = listOf(
                    "darkdesk.companion.telemetry",
                    "darkdesk.companion.clipboard",
                    "darkdesk.companion.notifications",
                    "darkdesk.companion.media"
                ),
                outgoingCapabilities = listOf(
                    "darkdesk.companion.input",
                    "darkdesk.companion.clipboard",
                    "darkdesk.companion.notifications",
                    "darkdesk.companion.media"
                ),
                minimumRole = DeviceRole.VIEWER
            ),
            PluginDescriptor(
                pluginId = "display",
                incomingCapabilities = listOf("darkdesk.display.stream"),
                outgoingCapabilities = listOf("darkdesk.display.control"),
                minimumRole = DeviceRole.STANDARD
            ),
            PluginDescriptor(
                pluginId = "bundle",
                incomingCapabilities = listOf("darkdesk.bundle.transfer"),
                outgoingCapabilities = listOf("darkdesk.bundle.transfer"),
                minimumRole = DeviceRole.ADMIN
            )
        )
    }
}
