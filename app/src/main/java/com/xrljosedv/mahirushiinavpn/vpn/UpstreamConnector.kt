package com.xrljosedv.mahirushiinavpn.vpn

import android.net.VpnService
import com.xrljosedv.mahirushiinavpn.data.CustomTunnelConfig
import com.xrljosedv.mahirushiinavpn.data.NetManipulatorState
import com.xrljosedv.mahirushiinavpn.data.ProxyNode
import com.xrljosedv.mahirushiinavpn.data.ProxyProtocol
import com.xrljosedv.mahirushiinavpn.data.VpnMode
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

object UpstreamConnector {
    private val consecutiveFailures = AtomicInteger(0)
    private val bypassUntilMs = AtomicLong(0L)
    @Volatile
    private var lastNodeId: String = ""

    fun resetCircuitBreaker(nodeId: String?) {
        lastNodeId = nodeId.orEmpty()
        consecutiveFailures.set(0)
        bypassUntilMs.set(0L)
        NetManipulatorState.updateTelemetry { it.copy(proxyBypassed = false) }
    }

    fun isProxyBypassed(): Boolean {
        val until = bypassUntilMs.get()
        if (until <= 0L) return false
        if (System.currentTimeMillis() > until) {
            bypassUntilMs.set(0L)
            consecutiveFailures.set(0)
            NetManipulatorState.updateTelemetry { it.copy(proxyBypassed = false) }
            return false
        }
        return true
    }

    fun openTcpUpstream(
        vpnService: VpnService,
        vpnMode: VpnMode,
        proxyNode: ProxyNode?,
        tunnelConfig: CustomTunnelConfig?,
        dstIp: String,
        dstPort: Int,
        allowDirectFailover: Boolean
    ): Socket {
        if (vpnMode == VpnMode.DIRECT_WIFI) {
            return openProtectedDirect(vpnService, dstIp, dstPort)
        }

        val activeTunnel = tunnelConfig?.takeIf { it.enabled && it.serverHost.isNotBlank() }
        val nodeKey = if (activeTunnel != null) {
            "TUN_${activeTunnel.serverHost}:${activeTunnel.serverPort}_${activeTunnel.protocol.name}"
        } else {
            proxyNode?.id.orEmpty()
        }

        if (activeTunnel == null && (proxyNode == null || proxyNode.protocol == ProxyProtocol.DIRECT_SHIELD)) {
            return openProtectedDirect(vpnService, dstIp, dstPort)
        }
        if (nodeKey != lastNodeId) {
            resetCircuitBreaker(nodeKey)
        }
        if (allowDirectFailover && isProxyBypassed()) {
            return openProtectedDirect(vpnService, dstIp, dstPort)
        }

        return try {
            val sock = if (activeTunnel != null) {
                when (activeTunnel.protocol) {
                    ProxyProtocol.SOCKS5 -> openViaSocks5(vpnService, activeTunnel.serverHost, activeTunnel.serverPort, dstIp, dstPort)
                    ProxyProtocol.SOCKS4 -> openViaSocks4(vpnService, activeTunnel.serverHost, activeTunnel.serverPort, dstIp, dstPort)
                    ProxyProtocol.HTTPS, ProxyProtocol.HTTP, ProxyProtocol.VPNGATE -> openViaHttpConnect(
                        vpnService,
                        activeTunnel.serverHost,
                        activeTunnel.serverPort,
                        dstIp,
                        dstPort,
                        useTls = activeTunnel.useTlsSni,
                        sniHost = activeTunnel.sniHost.ifBlank { activeTunnel.serverHost },
                        customPayload = activeTunnel.buildHttpPayload(dstIp, dstPort)
                    )
                    ProxyProtocol.DIRECT_SHIELD -> openProtectedDirect(vpnService, dstIp, dstPort)
                }
            } else {
                val p = proxyNode!!
                when (p.protocol) {
                    ProxyProtocol.SOCKS5 -> openViaSocks5(vpnService, p.host, p.port, dstIp, dstPort)
                    ProxyProtocol.SOCKS4 -> openViaSocks4(vpnService, p.host, p.port, dstIp, dstPort)
                    ProxyProtocol.HTTP, ProxyProtocol.HTTPS, ProxyProtocol.VPNGATE ->
                        openViaHttpConnect(vpnService, p.host, p.port, dstIp, dstPort, false, "", null)
                    ProxyProtocol.DIRECT_SHIELD -> openProtectedDirect(vpnService, dstIp, dstPort)
                }
            }
            consecutiveFailures.set(0)
            sock
        } catch (e: Exception) {
            if (allowDirectFailover) {
                val fails = consecutiveFailures.incrementAndGet()
                if (fails >= 2) {
                    bypassUntilMs.set(System.currentTimeMillis() + 60_000L)
                    NetManipulatorState.updateTelemetry {
                        it.copy(
                            proxyBypassed = true,
                            statusText = "Failover directo activo (proxy lento omitido)"
                        )
                    }
                }
                openProtectedDirect(vpnService, dstIp, dstPort)
            } else {
                throw e
            }
        }
    }

    private fun tuneSocket(socket: Socket) {
        runCatching {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.receiveBufferSize = 65536
            socket.sendBufferSize = 65536
        }
    }

    private fun openProtectedDirect(vpnService: VpnService, dstIp: String, dstPort: Int): Socket {
        val socket = Socket()
        tuneSocket(socket)
        socket.soTimeout = 0
        if (!vpnService.protect(socket)) throw IOException("VPN protect failed")
        socket.connect(InetSocketAddress(dstIp, dstPort), 3500)
        return socket
    }

    private fun wrapTlsIfRequested(rawSock: Socket, port: Int, useTls: Boolean, sniHost: String): Socket {
        if (!useTls) return rawSock
        val cleanSni = sniHost.trim()
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val sslSocket = factory.createSocket(rawSock, cleanSni.ifBlank { rawSock.inetAddress.hostAddress }, port, true) as SSLSocket
        if (cleanSni.isNotBlank()) {
            runCatching {
                val params = sslSocket.sslParameters
                params.serverNames = listOf(SNIHostName(cleanSni))
                sslSocket.sslParameters = params
            }
        }
        sslSocket.soTimeout = 2800
        sslSocket.startHandshake()
        return sslSocket
    }

    private fun openViaSocks5(
        vpnService: VpnService,
        proxyHost: String,
        proxyPort: Int,
        dstIp: String,
        dstPort: Int
    ): Socket {
        val socket = Socket()
        tuneSocket(socket)
        socket.soTimeout = 2200
        if (!vpnService.protect(socket)) throw IOException("VPN protect failed")
        socket.connect(InetSocketAddress(proxyHost, proxyPort), 1500)
        val out = socket.getOutputStream()
        val inp = socket.getInputStream()

        out.write(byteArrayOf(0x05, 0x01, 0x00))
        out.flush()
        val authResp = ByteArray(2)
        readExact(inp, authResp, 2)
        if (authResp[0].toInt() != 5 || authResp[1].toInt() != 0) {
            socket.close()
            throw IOException("SOCKS5 auth rejected")
        }

        val ipBytes = InetAddress.getByName(dstIp).address
        val req = byteArrayOf(
            0x05, 0x01, 0x00, 0x01,
            ipBytes[0], ipBytes[1], ipBytes[2], ipBytes[3],
            ((dstPort ushr 8) and 0xFF).toByte(),
            (dstPort and 0xFF).toByte()
        )
        out.write(req)
        out.flush()

        val head = ByteArray(4)
        readExact(inp, head, 4)
        if (head[1].toInt() != 0) {
            socket.close()
            throw IOException("SOCKS5 connect failed")
        }
        when (head[3].toInt() and 0xFF) {
            1 -> readExact(inp, ByteArray(6), 6)
            3 -> {
                val len = inp.read()
                if (len > 0) readExact(inp, ByteArray(len + 2), len + 2)
            }
            4 -> readExact(inp, ByteArray(18), 18)
        }
        socket.soTimeout = 0
        return socket
    }

    private fun openViaSocks4(
        vpnService: VpnService,
        proxyHost: String,
        proxyPort: Int,
        dstIp: String,
        dstPort: Int
    ): Socket {
        val socket = Socket()
        tuneSocket(socket)
        socket.soTimeout = 2200
        if (!vpnService.protect(socket)) throw IOException("VPN protect failed")
        socket.connect(InetSocketAddress(proxyHost, proxyPort), 1500)
        val out = socket.getOutputStream()
        val inp = socket.getInputStream()

        val ipBytes = InetAddress.getByName(dstIp).address
        val req = byteArrayOf(
            0x04, 0x01,
            ((dstPort ushr 8) and 0xFF).toByte(),
            (dstPort and 0xFF).toByte(),
            ipBytes[0], ipBytes[1], ipBytes[2], ipBytes[3],
            0x00
        )
        out.write(req)
        out.flush()
        val resp = ByteArray(8)
        readExact(inp, resp, 8)
        if (resp[1].toInt() != 0x5A) {
            socket.close()
            throw IOException("SOCKS4 connect failed")
        }
        socket.soTimeout = 0
        return socket
    }

    private fun openViaHttpConnect(
        vpnService: VpnService,
        proxyHost: String,
        proxyPort: Int,
        dstIp: String,
        dstPort: Int,
        useTls: Boolean,
        sniHost: String,
        customPayload: String?
    ): Socket {
        val rawSocket = Socket()
        tuneSocket(rawSocket)
        rawSocket.soTimeout = 2400
        if (!vpnService.protect(rawSocket)) throw IOException("VPN protect failed")
        rawSocket.connect(InetSocketAddress(proxyHost, proxyPort), 1600)
        val socket = try {
            wrapTlsIfRequested(rawSocket, proxyPort, useTls, sniHost)
        } catch (e: Exception) {
            runCatching { rawSocket.close() }
            throw e
        }
        val out = socket.getOutputStream()
        val inp = socket.getInputStream()

        val req = customPayload ?: "CONNECT $dstIp:$dstPort HTTP/1.1\r\nHost: $dstIp:$dstPort\r\nProxy-Connection: Keep-Alive\r\n\r\n"
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()

        val headerBuf = StringBuilder()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        var count = 0
        while (count < 2048) {
            val b = inp.read()
            if (b == -1) break
            headerBuf.append(b.toChar())
            if (prev3 == 13 && prev2 == 10 && prev1 == 13 && b == 10) break
            prev3 = prev2
            prev2 = prev1
            prev1 = b
            count++
        }
        val statusLine = headerBuf.toString().lineSequence().firstOrNull() ?: ""
        if (!statusLine.contains(" 200") && !statusLine.contains(" 101")) {
            socket.close()
            throw IOException("Tunnel HTTP failed: $statusLine")
        }
        socket.soTimeout = 0
        return socket
    }

    private fun readExact(inp: java.io.InputStream, buf: ByteArray, len: Int) {
        var off = 0
        while (off < len) {
            val r = inp.read(buf, off, len - off)
            if (r == -1) throw IOException("EOF during proxy handshake")
            off += r
        }
    }
}
