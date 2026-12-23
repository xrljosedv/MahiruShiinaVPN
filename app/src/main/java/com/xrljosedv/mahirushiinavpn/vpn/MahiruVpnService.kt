package com.xrljosedv.mahirushiinavpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.xrljosedv.mahirushiinavpn.MainActivity
import com.xrljosedv.mahirushiinavpn.R
import com.xrljosedv.mahirushiinavpn.data.AppPrefs
import com.xrljosedv.mahirushiinavpn.data.BlocklistEngine
import com.xrljosedv.mahirushiinavpn.data.FreeServerHarvester
import com.xrljosedv.mahirushiinavpn.data.NetManipulatorState
import com.xrljosedv.mahirushiinavpn.data.ProxyNode
import com.xrljosedv.mahirushiinavpn.data.ProxyProtocol
import com.xrljosedv.mahirushiinavpn.data.VpnMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet4Address

class MahiruVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.xrljosedv.mahirushiinavpn.ACTION_START"
        const val ACTION_STOP = "com.xrljosedv.mahirushiinavpn.ACTION_STOP"
        const val CHANNEL_ID = "mahiru_vpn_channel"
        const val NOTIF_ID = 1001
        private val GAME_PACKAGES = setOf(
            "com.dts.freefireth",
            "com.dts.freefiremax"
        )
        @Volatile
        var isRunning: Boolean = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()
    private var tunInterface: ParcelFileDescriptor? = null
    private var engine: NetPacketEngine? = null
    private var rotateJob: Job? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallbackRegistered = false
    @Volatile
    private var lastCarrierDns: List<String> = emptyList()

    private val physicalNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updatePhysicalNetwork(network)
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) {
                updatePhysicalNetwork(network)
            }
        }

        override fun onLost(network: Network) {
            runCatching {
                val cm = connectivityManager ?: return@runCatching
                val fallback = cm.allNetworks.firstOrNull { n ->
                    val c = cm.getNetworkCapabilities(n)
                    c != null &&
                        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                }
                if (fallback != null) {
                    updatePhysicalNetwork(fallback)
                } else {
                    setUnderlyingNetworks(null)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        registerPhysicalNetworkWatcher()
    }

    private fun registerPhysicalNetworkWatcher() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(req, physicalNetworkCallback)
            networkCallbackRegistered = true
            cm.allNetworks.firstOrNull { n ->
                val c = cm.getNetworkCapabilities(n)
                c != null &&
                    c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }?.let { updatePhysicalNetwork(it) }
        }
    }

    private fun unregisterPhysicalNetworkWatcher() {
        if (!networkCallbackRegistered) return
        runCatching { connectivityManager?.unregisterNetworkCallback(physicalNetworkCallback) }
        networkCallbackRegistered = false
    }

    private fun updatePhysicalNetwork(network: Network) {
        runCatching {
            if (isRunning) {
                setUnderlyingNetworks(arrayOf(network))
            }
            val lp = connectivityManager?.getLinkProperties(network)
            val v4Dns = lp?.dnsServers
                ?.filterIsInstance<Inet4Address>()
                ?.mapNotNull { it.hostAddress }
                ?.filter { it.isNotBlank() && !it.startsWith("10.88.") }
                ?: emptyList()
            if (v4Dns.isNotEmpty()) {
                lastCarrierDns = v4Dns.distinct().take(3)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForegroundSafe("Conectando MahiruShiinaVPN...")
        startVpnTunnel()
        return START_STICKY
    }

    private fun startVpnTunnel() {
        scope.launch {
            val prefs = AppPrefs(this@MahiruVpnService)
            BlocklistEngine.syncCustomDomains(prefs.customBlockedDomains)
            val mode = prefs.vpnMode
            var selectedNode = prefs.getSelectedNode()

            NetManipulatorState.updateTelemetry {
                it.copy(
                    connecting = true,
                    connected = false,
                    vpnMode = mode,
                    proxyBypassed = false,
                    statusText = if (mode == VpnMode.DIRECT_WIFI) {
                        "Activando Red Normal (Wi-Fi Propia)..."
                    } else {
                        "Verificando nodo gratuito activo..."
                    }
                )
            }

            if (mode == VpnMode.PROXY_VPN && selectedNode == null) {
                val harvester = FreeServerHarvester(this@MahiruVpnService)
                selectedNode = harvester.findBestAutoNode()
                prefs.saveSelectedNode(selectedNode)
            }

            establishTunnel(prefs, mode, selectedNode)

            rotateJob?.cancel()
            if (prefs.autoRotateIp && mode == VpnMode.PROXY_VPN) {
                rotateJob = launch {
                    val harvester = FreeServerHarvester(this@MahiruVpnService)
                    while (isActive && isRunning) {
                        delay(10 * 60 * 1000L)
                        if (!isRunning) break
                        val nextNode = harvester.findBestAutoNode()
                        prefs.saveSelectedNode(nextNode)
                        establishTunnel(prefs, mode, nextNode)
                    }
                }
            }
        }
    }

    private suspend fun establishTunnel(prefs: AppPrefs, mode: VpnMode, node: ProxyNode?) {
        tunnelMutex.withLock {
            engine?.stop()
            runCatching { tunInterface?.close() }
            UpstreamConnector.resetCircuitBreaker(node?.id)

            val tunnelCfg = prefs.customTunnelConfig.takeIf { it.enabled && it.serverHost.isNotBlank() }
            val mtu = tunnelCfg?.customMtu ?: if (mode == VpnMode.DIRECT_WIFI && prefs.gameLowLatency) 1400 else if (prefs.wifiBypass) 1380 else 1500
            val builder = Builder()
                .setSession("MahiruShiinaVPN v2.8")
                .setBlocking(true)
                .setMtu(mtu)
                .addAddress("10.88.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer(prefs.dnsProvider.primary)
                .addDnsServer(prefs.dnsProvider.secondary)
                .addDnsServer("1.1.1.1")

            if (prefs.blockIpv6Leak) {
                runCatching {
                    builder.addAddress("fd00:88::2", 128)
                    builder.addRoute("::", 0)
                }
            }

            val splitApps = prefs.splitTargetPackages
            if (splitApps.isNotEmpty()) {
                val allowed = if (prefs.directGameBypass) {
                    splitApps.filterNot { it in GAME_PACKAGES }
                } else {
                    splitApps.toList()
                }
                if (allowed.isNotEmpty()) {
                    allowed.forEach { pkg ->
                        if (pkg != packageName) {
                            runCatching { builder.addAllowedApplication(pkg) }
                        }
                    }
                } else {
                    runCatching { builder.addDisallowedApplication(packageName) }
                    if (prefs.directGameBypass) {
                        GAME_PACKAGES.forEach { pkg ->
                            runCatching { builder.addDisallowedApplication(pkg) }
                        }
                    }
                }
            } else {
                runCatching { builder.addDisallowedApplication(packageName) }
                if (prefs.directGameBypass) {
                    GAME_PACKAGES.forEach { pkg ->
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            val pfd = builder.establish()
            if (pfd == null) {
                isRunning = false
                NetManipulatorState.updateTelemetry {
                    it.copy(connected = false, connecting = false, statusText = "Permiso VPN requerido")
                }
                stopSelf()
                return
            }

            tunInterface = pfd
            isRunning = true

            runCatching {
                val cm = connectivityManager
                val activePhys = cm?.allNetworks?.firstOrNull { n ->
                    val c = cm.getNetworkCapabilities(n)
                    c != null &&
                        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                }
                if (activePhys != null) {
                    setUnderlyingNetworks(arrayOf(activePhys))
                    updatePhysicalNetwork(activePhys)
                }
            }

            NetManipulatorState.setPlay(resetHeld = true)
            val pktEngine = NetPacketEngine(
                this,
                prefs,
                mode,
                node,
                tunnelCfg,
                mtu,
                lastCarrierDns
            )
            engine = pktEngine
            pktEngine.start(pfd.fileDescriptor)

            val statusLabel = when {
                prefs.directGameBypass && mode == VpnMode.DIRECT_WIFI -> "Red Normal • Free Fire directo (Sin túnel)"
                mode == VpnMode.DIRECT_WIFI -> "Red Normal • Wi-Fi Propia + Anti-999"
                tunnelCfg != null -> "Túnel ${tunnelCfg.operatorName} (${tunnelCfg.serverHost}:${tunnelCfg.serverPort})"
                node == null || node.protocol == ProxyProtocol.DIRECT_SHIELD -> "Escudo Directo • ${prefs.dnsProvider.label}"
                else -> "${node.countryName} (${node.protocol.label} • ${node.pingMs}ms)"
            }

            NetManipulatorState.updateTelemetry {
                it.copy(
                    connected = true,
                    connecting = false,
                    vpnMode = mode,
                    activeNode = node,
                    connectedSinceMs = System.currentTimeMillis(),
                    statusText = statusLabel,
                    proxyBypassed = false
                )
            }
            startForegroundSafe("Conectado • $statusLabel")
        }
    }

    private fun stopVpn() {
        isRunning = false
        rotateJob?.cancel()
        NetManipulatorState.setPlay(resetHeld = true)
        engine?.stop()
        engine = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        UpstreamConnector.resetCircuitBreaker(null)
        NetManipulatorState.updateTelemetry {
            it.copy(
                connected = false,
                connecting = false,
                downBytesPerSec = 0L,
                upBytesPerSec = 0L,
                connectedSinceMs = 0L,
                statusText = "Desconectado",
                proxyBypassed = false
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundSafe(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MahiruShiinaVPN Servicio",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MahiruVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("MahiruShiinaVPN v2.8")
            .setContentText(contentText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .addAction(0, "Desconectar", stopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        isRunning = false
        unregisterPhysicalNetworkWatcher()
        rotateJob?.cancel()
        engine?.stop()
        runCatching { tunInterface?.close() }
        scope.cancel()
        super.onDestroy()
    }
}
