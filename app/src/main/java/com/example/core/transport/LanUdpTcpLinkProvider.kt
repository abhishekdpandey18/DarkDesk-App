package com.example.core.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import com.example.AppVersion
import com.example.core.protocol.DualWireFrame
import com.example.core.protocol.DualWireFrameCodec
import com.example.network.DarkDeskProtocol
import com.example.network.UnifiedAutoConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets

/**
 * Stateless UDP 5901 identity beacon matching `kdeconnect-kde` / DarkDesk Host (Rust) v2.6.2.
 */
data class LanUdpIdentityPacket(
    val id: Long = System.currentTimeMillis(),
    val deviceId: String,
    val deviceName: String,
    val deviceType: String = "phone",
    val protocolVersion: String = AppVersion.PROTOCOL_VERSION,
    val tcpPort: Int = AppVersion.CONTROL_PORT,
    val incomingCapabilities: List<String> = AppVersion.V25_INCOMING_CAPABILITIES,
    val outgoingCapabilities: List<String> = AppVersion.V25_OUTGOING_CAPABILITIES
) {
    fun toWireFrame(): DualWireFrame.JsonNetworkPacket {
        val inc = incomingCapabilities.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        val out = outgoingCapabilities.joinToString(",") { "\"${DarkDeskProtocol.escapeJson(it)}\"" }
        val body = buildString {
            append("""{"deviceId":"${DarkDeskProtocol.escapeJson(deviceId)}"""")
            append(""","deviceName":"${DarkDeskProtocol.escapeJson(deviceName)}"""")
            append(""","deviceType":"${DarkDeskProtocol.escapeJson(deviceType)}"""")
            append(""","protocolVersion":"${DarkDeskProtocol.escapeJson(protocolVersion)}"""")
            append(""","tcpPort":$tcpPort""")
            append(""","incomingCapabilities":[$inc]""")
            append(""","outgoingCapabilities":[$out]}""")
        }
        return DualWireFrame.JsonNetworkPacket(
            id = id,
            type = PACKET_TYPE_IDENTITY,
            bodyJson = body
        )
    }

    fun toBytes(): ByteArray = DualWireFrameCodec.encodeJsonNetworkPacket(toWireFrame())

    companion object {
        const val PACKET_TYPE_IDENTITY = "darkdesk.identity"

        @Suppress("UNCHECKED_CAST")
        fun fromBytes(bytes: ByteArray): LanUdpIdentityPacket? = runCatching {
            val raw = String(bytes, StandardCharsets.UTF_8).trim()
            val frame = DualWireFrameCodec.parseJsonNetworkPacket(raw)
            if (frame.type != PACKET_TYPE_IDENTITY) return null
            val body = DarkDeskProtocol.parseJsonObject(frame.bodyJson) ?: return null
            val deviceId = body["deviceId"]?.toString()?.trim().orEmpty()
            val deviceName = body["deviceName"]?.toString()?.trim().orEmpty()
            if (deviceId.isEmpty() || deviceName.isEmpty()) return null
            val inc = (body["incomingCapabilities"] as? List<Any?>)
                ?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val out = (body["outgoingCapabilities"] as? List<Any?>)
                ?.mapNotNull { it?.toString()?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            LanUdpIdentityPacket(
                id = frame.id,
                deviceId = deviceId,
                deviceName = deviceName,
                deviceType = body["deviceType"]?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: "desktop",
                protocolVersion = body["protocolVersion"]?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                    ?: AppVersion.PROTOCOL_VERSION,
                tcpPort = (body["tcpPort"] as? Number)?.toInt()?.coerceIn(1, 65535) ?: AppVersion.CONTROL_PORT,
                incomingCapabilities = inc,
                outgoingCapabilities = out
            )
        }.getOrNull()
    }
}

/**
 * Stateless UDP `5901` broadcast discovery provider that bypasses mDNS/Avahi drops
 * on strict routers while explicitly binding sockets to the active Wi-Fi [Network].
 */
class LanUdpTcpLinkProvider : LinkProvider {
    override val type: LinkType = LinkType.LAN_MDNS
    override var isActive: Boolean = false
        private set

    override fun start() { isActive = true }
    override fun stop() { isActive = false }

    /**
     * Broadcasts a UDP `5901` identity packet to `255.255.255.255` and active IPv4 subnet
     * broadcast addresses, holding multicast & low-latency Wi-Fi locks strictly for the burst.
     */
    suspend fun broadcastIdentity(
        context: Context,
        identity: LanUdpIdentityPacket,
        port: Int = AppVersion.UDP_DISCOVERY_PORT
    ): Int = withContext(Dispatchers.IO) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("DarkDesk:Udp5901")?.apply {
            setReferenceCounted(false)
        }
        val wifiLock = wifiManager?.createWifiLock(
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
            "DarkDesk:UdpBurst"
        )?.apply {
            setReferenceCounted(false)
        }
        val activeWifiNetwork: Network? = UnifiedAutoConnector.findActiveWifiNetwork(context)
        val targets = collectBroadcastAddresses(context, activeWifiNetwork)
        val payload = identity.toBytes()
        var sentCount = 0

        try {
            runCatching { multicastLock?.acquire() }
            runCatching { wifiLock?.acquire() }
            DatagramSocket().use { socket ->
                socket.broadcast = true
                if (activeWifiNetwork != null) {
                    runCatching { activeWifiNetwork.bindSocket(socket) }
                }
                for (addr in targets) {
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, addr, port))
                        sentCount++
                    }
                }
            }
        } finally {
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }
        sentCount
    }

    /**
     * Computes IPv4 subnet broadcast addresses for the active Wi-Fi link plus `255.255.255.255`.
     */
    fun collectBroadcastAddresses(context: Context, wifiNetwork: Network?): List<InetAddress> {
        val results = LinkedHashSet<InetAddress>()
        runCatching { results.add(InetAddress.getByName("255.255.255.255")) }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val linkProps = if (wifiNetwork != null) cm?.getLinkProperties(wifiNetwork) else null
        linkProps?.linkAddresses?.forEach { linkAddr ->
            val inet = linkAddr.address
            if (inet is Inet4Address && linkAddr.prefixLength in 1..31) {
                computeIpv4Broadcast(inet, linkAddr.prefixLength)?.let(results::add)
            }
        }

        if (results.size <= 1) {
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    iface.interfaceAddresses.forEach { ia ->
                        ia.broadcast?.let(results::add)
                    }
                }
            }
        }
        return results.toList()
    }

    companion object {
        fun computeIpv4Broadcast(address: Inet4Address, prefixLength: Int): InetAddress? {
            if (prefixLength !in 1..31) return null
            val addrBytes = address.address
            val ipInt = ((addrBytes[0].toInt() and 0xFF) shl 24) or
                ((addrBytes[1].toInt() and 0xFF) shl 16) or
                ((addrBytes[2].toInt() and 0xFF) shl 8) or
                (addrBytes[3].toInt() and 0xFF)
            val mask = (-1 shl (32 - prefixLength))
            val bcast = ipInt or mask.inv()
            val out = byteArrayOf(
                ((bcast ushr 24) and 0xFF).toByte(),
                ((bcast ushr 16) and 0xFF).toByte(),
                ((bcast ushr 8) and 0xFF).toByte(),
                (bcast and 0xFF).toByte()
            )
            return runCatching { InetAddress.getByAddress(out) }.getOrNull()
        }

        /**
         * Performs a real ephemeral loopback UDP `Identity` round-trip check for Diagnostics.
         */
        fun runLoopbackSelfTest(): Boolean = runCatching {
            val loopback = InetAddress.getByName("127.0.0.1")
            DatagramSocket(0, loopback).use { receiver ->
                receiver.soTimeout = 500
                val sample = LanUdpIdentityPacket(
                    id = 5901L,
                    deviceId = "selftest-local",
                    deviceName = AppVersion.DISPLAY_TITLE
                )
                val bytes = sample.toBytes()
                DatagramSocket().use { sender ->
                    sender.send(DatagramPacket(bytes, bytes.size, InetSocketAddress(loopback, receiver.localPort)))
                }
                val recvBuf = ByteArray(4096)
                val packet = DatagramPacket(recvBuf, recvBuf.size)
                receiver.receive(packet)
                val decoded = LanUdpIdentityPacket.fromBytes(packet.data.copyOf(packet.length))
                decoded?.deviceId == "selftest-local" &&
                    decoded.protocolVersion == AppVersion.PROTOCOL_VERSION &&
                    decoded.tcpPort == AppVersion.CONTROL_PORT
            }
        }.getOrDefault(false)
    }
}
