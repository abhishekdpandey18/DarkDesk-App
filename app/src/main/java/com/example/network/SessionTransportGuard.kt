package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log

/**
 * Snapshot of the device's real active network transport state for connection badges and diagnostics.
 */
data class ActiveTransportInfo(
    val transportLabel: String,
    val hasWifi: Boolean,
    val hasVpn: Boolean,
    val hasEthernet: Boolean,
    val hasCellular: Boolean,
    val isUnprotectedWifi: Boolean,
    val isWifiLockHeld: Boolean
)

/**
 * Manages real-hardware Wi-Fi low-latency locking during active DarkDesk streaming sessions.
 * Uses `WIFI_MODE_FULL_LOW_LATENCY` on API 29+ (falling back to `WIFI_MODE_FULL_HIGH_PERF` on API 24–28)
 * so the radio stays responsive and avoids Doze/power-save latency spikes.
 */
class SessionTransportGuard(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun acquireLowLatencyLock() {
        runCatching {
            val wm = wifiManager ?: return
            if (wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, LOCK_TAG).apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
                Log.d(TAG, "Acquired low-latency WifiLock")
            }
        }.onFailure { e ->
            Log.w(TAG, "Unable to acquire WifiLock: ${e.message}")
        }
    }

    @Synchronized
    fun releaseLowLatencyLock() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
                Log.d(TAG, "Released low-latency WifiLock")
            }
        }.onFailure { e ->
            Log.w(TAG, "Unable to release WifiLock: ${e.message}")
        }
    }

    fun isLockHeld(): Boolean = runCatching { wifiLock?.isHeld == true }.getOrDefault(false)

    /**
     * Returns the active Wi-Fi [Network] handle when available, useful for diagnostics or LAN socket routing.
     */
    @Suppress("DEPRECATION")
    fun findActiveWifiNetwork(): Network? {
        val cm = connectivityManager ?: return null
        return runCatching {
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        }.getOrNull()
    }

    fun inspectTransport(): ActiveTransportInfo {
        val cm = connectivityManager
        val active = cm?.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val hasEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val hasCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val label = when {
            hasVpn && hasWifi -> "Wi-Fi + VPN"
            hasVpn && hasEthernet -> "Ethernet + VPN"
            hasVpn -> "VPN"
            hasEthernet -> "Ethernet"
            hasWifi -> "Wi-Fi"
            hasCellular -> "Cellular"
            else -> "Offline"
        }
        return ActiveTransportInfo(
            transportLabel = label,
            hasWifi = hasWifi,
            hasVpn = hasVpn,
            hasEthernet = hasEthernet,
            hasCellular = hasCellular,
            isUnprotectedWifi = hasWifi && !hasVpn,
            isWifiLockHeld = isLockHeld()
        )
    }

    companion object {
        private const val TAG = "DarkDeskTransport"
        private const val LOCK_TAG = "DarkDesk:LowLatencyStream"
    }
}
