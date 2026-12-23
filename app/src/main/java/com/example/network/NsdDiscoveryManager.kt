package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Discovers Linux DarkDesk hosts broadcasting `_darkdesk._tcp.` over the local Wi-Fi network
 * via Android's [NsdManager] (mDNS) with multicast lock lifecycle management.
 */
class NsdDiscoveryManager(context: Context) {

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val isReleased = AtomicBoolean(false)
    private val callbackExecutor = Executors.newSingleThreadExecutor()
    private val safeCallbackExecutor = Executor { runnable ->
        if (!isReleased.get() && !callbackExecutor.isShutdown) {
            runCatching { callbackExecutor.execute(runnable) }
        }
    }

    private var multicastLock: WifiManager.MulticastLock? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val activeInfoCallbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()

    private val _hosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val hosts: StateFlow<List<DiscoveredHost>> = _hosts.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun startDiscovery() {
        if (isReleased.get() || _isScanning.value) return
        val manager = nsdManager
        if (manager == null) {
            _errorMessage.value = "Network Service Discovery is unavailable on this device."
            return
        }

        _errorMessage.value = null
        acquireMulticastLock()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "mDNS discovery started for $regType")
                _isScanning.value = true
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "Service found: ${serviceInfo.serviceName}")
                if (!serviceInfo.serviceType.contains("_darkdesk._tcp")) return
                resolveHost(manager, serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "Service lost: ${serviceInfo.serviceName}")
                val key = serviceInfo.serviceName
                removeServiceCallbackIfPresent(manager, key)
                _hosts.update { list -> list.filterNot { it.id == key } }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "mDNS discovery stopped for $serviceType")
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Start discovery failed: $errorCode")
                _errorMessage.value = "Discovery start failed (code $errorCode)."
                _isScanning.value = false
                releaseMulticastLock()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Stop discovery failed: $errorCode")
                _isScanning.value = false
            }
        }

        discoveryListener = listener
        try {
            manager.discoverServices(
                DarkDeskProtocol.MDNS_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to invoke discoverServices", e)
            _errorMessage.value = e.message ?: "Unable to start mDNS scan."
            _isScanning.value = false
            releaseMulticastLock()
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        val listener = discoveryListener
        if (manager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activeInfoCallbacks.values.forEach { callback ->
                    runCatching { manager.unregisterServiceInfoCallback(callback) }
                }
            }
            activeInfoCallbacks.clear()

            if (listener != null) {
                runCatching { manager.stopServiceDiscovery(listener) }
            }
        }
        discoveryListener = null
        _isScanning.value = false
        releaseMulticastLock()
    }

    fun restartDiscovery() {
        stopDiscovery()
        _hosts.value = emptyList()
        startDiscovery()
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun resolveHost(manager: NsdManager, serviceInfo: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val key = serviceInfo.serviceName
            removeServiceCallbackIfPresent(manager, key)

            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.w(TAG, "ServiceInfoCallback registration failed for $key: $errorCode")
                }

                override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                    val hostAddress = updatedInfo.hostAddresses.firstOrNull()?.hostAddress ?: return
                    upsertHost(updatedInfo, hostAddress)
                }

                override fun onServiceLost() {
                    _hosts.update { list -> list.filterNot { it.id == key } }
                }

                override fun onServiceInfoCallbackUnregistered() {
                    activeInfoCallbacks.remove(key)
                }
            }

            activeInfoCallbacks[key] = callback
            runCatching {
                manager.registerServiceInfoCallback(serviceInfo, safeCallbackExecutor, callback)
            }.onFailure {
                activeInfoCallbacks.remove(key)
            }
        } else {
            @Suppress("DEPRECATION")
            manager.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "Legacy resolveService failed for ${info.serviceName}: $errorCode")
                    }

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val hostAddress = info.host?.hostAddress ?: return
                        upsertHost(info, hostAddress)
                    }
                }
            )
        }
    }

    private fun upsertHost(info: NsdServiceInfo, ipAddress: String) {
        val attributes = info.attributes
        val resolution = attributes["res"]?.toString(StandardCharsets.UTF_8) ?: "1920x1080"
        val distro = attributes["distro"]?.toString(StandardCharsets.UTF_8) ?: "Linux"
        val controlPort = attributes["ctrl_port"]
            ?.toString(StandardCharsets.UTF_8)
            ?.toIntOrNull()
            ?: DarkDeskProtocol.DEFAULT_CONTROL_PORT

        val discovered = DiscoveredHost(
            id = info.serviceName,
            name = info.serviceName.removeSuffix(".local").trim(),
            ipAddress = ipAddress,
            videoPort = if (info.port > 0) info.port else DarkDeskProtocol.DEFAULT_VIDEO_PORT,
            controlPort = controlPort,
            resolution = resolution,
            distroHint = distro,
            connectionMode = ConnectionMode.WIFI
        )

        _hosts.update { current ->
            val filtered = current.filterNot { it.id == discovered.id }
            (filtered + discovered).sortedBy { it.name.lowercase() }
        }
    }

    private fun removeServiceCallbackIfPresent(manager: NsdManager, key: String) {
        val existing = activeInfoCallbacks.remove(key) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { manager.unregisterServiceInfoCallback(existing) }
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("DarkDesk_mDNS")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        stopDiscovery()
        runCatching { callbackExecutor.shutdown() }
    }

    companion object {
        private const val TAG = "DarkDeskNsd"
    }
}
