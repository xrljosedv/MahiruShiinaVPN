package com.xrljosedv.mahirushiinavpn.vpn

import android.net.VpnService
import android.os.Process
import com.xrljosedv.mahirushiinavpn.data.AppPrefs
import com.xrljosedv.mahirushiinavpn.data.BlocklistEngine
import com.xrljosedv.mahirushiinavpn.data.CustomTunnelConfig
import com.xrljosedv.mahirushiinavpn.data.NetActionMode
import com.xrljosedv.mahirushiinavpn.data.NetDirection
import com.xrljosedv.mahirushiinavpn.data.NetManipulatorState
import com.xrljosedv.mahirushiinavpn.data.ProxyNode
import com.xrljosedv.mahirushiinavpn.data.VpnMode
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory
import kotlin.random.Random

class NetPacketEngine(
    private val vpnService: VpnService,
    private val prefs: AppPrefs,
    private val vpnMode: VpnMode,
    private val activeNode: ProxyNode?,
    private val tunnelConfig: CustomTunnelConfig?,
    private val tunMtu: Int = 1400,
    private val carrierDnsServers: List<String> = emptyList()
) {
    private val running = AtomicBoolean(false)
    private val bytesDown = AtomicLong(0L)
    private val bytesUp = AtomicLong(0L)
    private val pendingDelayTasks = AtomicInteger(0)
    private val lastPingMs = AtomicInteger(-1)
    private val tunWriteErrors = AtomicLong(0L)
    private val protectErrors = AtomicLong(0L)
    private val dnsFailCounts = ConcurrentHashMap<String, Int>()
    private val dnsSkipUntilMs = ConcurrentHashMap<String, Long>()

    private val maxTcpPayload = (tunMtu - 60).coerceIn(1180, 1400)
    private val mssOption = PacketUtils.buildMssOption(maxTcpPayload)
    private val maxUdpFlows = if (prefs.ultraLiteMode) 96 else 160
    private val maxTcpFlows = if (prefs.ultraLiteMode) 300 else 460

    private val dnsExecutor = Executors.newFixedThreadPool(10, daemonFactory("MahiruDns"))
    private val udpTxExecutor = Executors.newFixedThreadPool(4, daemonFactory("MahiruUdpTx"))
    private val udpRxPool = Executors.newCachedThreadPool(daemonFactory("MahiruUdpRx"))
    private val tcpConnectExecutor = Executors.newFixedThreadPool(12, daemonFactory("MahiruTcpConn"))
    private val tcpTxExecutor = Executors.newFixedThreadPool(8, daemonFactory("MahiruTcpTx"))
    private val tcpReaderPool = Executors.newCachedThreadPool(daemonFactory("MahiruTcpRx"))
    private val scheduler: ScheduledExecutorService = Executors.newScheduledThreadPool(3, daemonFactory("MahiruSched"))
    private val tunWriteQueue = LinkedBlockingQueue<ByteArray>(4096)

    private val staticDohHosts = mapOf(
        "cloudflare-dns.com" to "1.1.1.1",
        "family.cloudflare-dns.com" to "1.1.1.3",
        "dns.google" to "8.8.8.8",
        "family.adguard-dns.com" to "94.140.14.15",
        "dns.adguard-dns.com" to "94.140.14.14",
        "family.dns.mullvad.net" to "194.242.2.6",
        "dns.quad9.net" to "9.9.9.9"
    )

    private val dohDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val mapped = staticDohHosts[hostname.lowercase()]
            if (mapped != null) {
                return listOf(InetAddress.getByName(mapped))
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    private val protectedSocketFactory = object : SocketFactory() {
        private val delegate = SocketFactory.getDefault()
        override fun createSocket(): Socket = delegate.createSocket().also {
            if (!vpnService.protect(it)) protectErrors.incrementAndGet()
        }
        override fun createSocket(host: String?, port: Int): Socket = delegate.createSocket(host, port).also {
            if (!vpnService.protect(it)) protectErrors.incrementAndGet()
        }
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            delegate.createSocket(host, port, localHost, localPort).also {
                if (!vpnService.protect(it)) protectErrors.incrementAndGet()
            }
        override fun createSocket(host: InetAddress?, port: Int): Socket = delegate.createSocket(host, port).also {
            if (!vpnService.protect(it)) protectErrors.incrementAndGet()
        }
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            delegate.createSocket(address, port, localAddress, localPort).also {
                if (!vpnService.protect(it)) protectErrors.incrementAndGet()
            }
    }

    private val dohClient = OkHttpClient.Builder()
        .dns(dohDns)
        .socketFactory(protectedSocketFactory)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .writeTimeout(2, TimeUnit.SECONDS)
        .build()

    private val udpFlows = ConcurrentHashMap<Int, UdpFlow>()
    private val udpCreateLock = Any()

    private val tcpFlows = ConcurrentHashMap<String, TcpFlow>()
    private val dnsCache = ConcurrentHashMap<String, Pair<Long, ByteArray>>()
    private val teleportBurstQueue = ConcurrentLinkedQueue<() -> Unit>()

    @Volatile
    private var tunWriterThread: Thread? = null

    private fun daemonFactory(prefix: String): ThreadFactory {
        val counter = AtomicInteger(1)
        return ThreadFactory { r ->
            Thread(r, "$prefix-${counter.getAndIncrement()}").apply { isDaemon = true }
        }
    }

    private class UdpFlow(
        val srcPort: Int,
        val srcIp: ByteArray,
        val socket: DatagramSocket,
        @Volatile var lastActiveMs: Long = System.currentTimeMillis()
    ) {
        val closed = AtomicBoolean(false)
        fun close() {
            if (closed.compareAndSet(false, true)) {
                runCatching { socket.close() }
            }
        }
    }

    private inner class TcpFlow(
        val key: String,
        val srcIp: ByteArray,
        val srcPort: Int,
        val dstIp: ByteArray,
        val dstPort: Int,
        val clientIsn: Long
    ) {
        val dstIpStr = PacketUtils.ipBytesToString(dstIp, 0)
        private var serverSeq: Long = Random.nextInt(100000, 90000000).toLong()
        private var clientNextSeq: Long = (clientIsn + 1L) and 0xFFFFFFFFL
        @Volatile var upstream: Socket? = null
        val closed = AtomicBoolean(false)
        val connected = AtomicBoolean(false)
        val draining = AtomicBoolean(false)
        @Volatile var clientHalfClosed = false
        @Volatile var shutdownOutPending = false
        @Volatile var lastActiveMs = System.currentTimeMillis()
        val pendingWrites = ConcurrentLinkedQueue<ByteArray>()
        private val outOfOrder = HashMap<Long, ByteArray>()
        private val seqLock = Any()

        fun resendSynAckIfReady() {
            if (!connected.get() || closed.get()) return
            val sSeq: Long
            val cAck: Long
            synchronized(seqLock) {
                sSeq = (serverSeq - 1L) and 0xFFFFFFFFL
                cAck = clientNextSeq
            }
            val synAck = PacketUtils.buildTcpIpv4Packet(
                dstIp, dstPort, srcIp, srcPort,
                sSeq, cAck,
                0x12, 65535,
                tcpOptions = mssOption
            )
            writeRawTun(synAck)
        }

        fun startConnect() {
            tcpConnectExecutor.execute {
                try {
                    val allowDirectFallback = !prefs.killSwitch && (prefs.autoFailover || prefs.gameLowLatency)
                    val sock = UpstreamConnector.openTcpUpstream(
                        vpnService,
                        vpnMode,
                        activeNode,
                        tunnelConfig,
                        dstIpStr,
                        dstPort,
                        allowDirectFallback
                    )
                    if (closed.get()) {
                        runCatching { sock.close() }
                        return@execute
                    }
                    upstream = sock
                    connected.set(true)
                    val sSeq: Long
                    val cAck: Long
                    synchronized(seqLock) {
                        sSeq = serverSeq
                        cAck = clientNextSeq
                        serverSeq = (serverSeq + 1L) and 0xFFFFFFFFL
                    }
                    val synAck = PacketUtils.buildTcpIpv4Packet(
                        dstIp, dstPort, srcIp, srcPort,
                        sSeq, cAck,
                        0x12, 65535,
                        tcpOptions = mssOption
                    )
                    writeRawTun(synAck)
                    scheduleDrain()

                    tcpReaderPool.execute {
                        readLoopFromUpstream(sock)
                    }
                } catch (_: Exception) {
                    sendRstAndClose()
                }
            }
        }

        fun onClientPacket(flags: Int, seq: Long, payload: ByteArray?) {
            lastActiveMs = System.currentTimeMillis()
            if ((flags and 0x04) != 0) {
                close()
                return
            }
            if (payload != null && payload.isNotEmpty()) {
                val orderedChunks = ArrayList<ByteArray>(2)
                var ackNow: Long
                var srvSeqNow: Long
                synchronized(seqLock) {
                    val diff = PacketUtils.tcpSeqDiff(seq, clientNextSeq)
                    if (diff == 0) {
                        orderedChunks.add(payload)
                        clientNextSeq = (clientNextSeq + payload.size.toLong()) and 0xFFFFFFFFL
                    } else if (diff < 0) {
                        val overlap = -diff
                        if (overlap < payload.size) {
                            val fresh = payload.copyOfRange(overlap, payload.size)
                            orderedChunks.add(fresh)
                            clientNextSeq = (clientNextSeq + fresh.size.toLong()) and 0xFFFFFFFFL
                        }
                    } else if (outOfOrder.size < 24) {
                        outOfOrder[seq] = payload
                    }

                    var drainedOoo = true
                    while (drainedOoo && outOfOrder.isNotEmpty()) {
                        drainedOoo = false
                        val it = outOfOrder.entries.iterator()
                        while (it.hasNext()) {
                            val entry = it.next()
                            val d = PacketUtils.tcpSeqDiff(entry.key, clientNextSeq)
                            if (d == 0) {
                                orderedChunks.add(entry.value)
                                clientNextSeq = (clientNextSeq + entry.value.size.toLong()) and 0xFFFFFFFFL
                                it.remove()
                                drainedOoo = true
                                break
                            } else if (d < 0) {
                                val ov = -d
                                if (ov < entry.value.size) {
                                    val fresh = entry.value.copyOfRange(ov, entry.value.size)
                                    orderedChunks.add(fresh)
                                    clientNextSeq = (clientNextSeq + fresh.size.toLong()) and 0xFFFFFFFFL
                                }
                                it.remove()
                                drainedOoo = true
                                break
                            }
                        }
                    }
                    ackNow = clientNextSeq
                    srvSeqNow = serverSeq
                }

                if (connected.get()) {
                    val ackPkt = PacketUtils.buildTcpIpv4Packet(
                        dstIp, dstPort, srcIp, srcPort,
                        srvSeqNow, ackNow,
                        0x10, 65535
                    )
                    writeRawTun(ackPkt)
                }

                for (chunk in orderedChunks) {
                    if (pendingWrites.size < 384) {
                        pendingWrites.add(chunk)
                    } else {
                        sendRstAndClose()
                        return
                    }
                }
                if (orderedChunks.isNotEmpty()) {
                    scheduleDrain()
                }
            }
            if ((flags and 0x01) != 0 && !clientHalfClosed) {
                val ackFin: Long
                val sSeqFin: Long
                synchronized(seqLock) {
                    val finSeq = (seq + (payload?.size ?: 0).toLong()) and 0xFFFFFFFFL
                    val diff = PacketUtils.tcpSeqDiff(finSeq, clientNextSeq)
                    if (diff == 0) {
                        clientNextSeq = (clientNextSeq + 1L) and 0xFFFFFFFFL
                    }
                    ackFin = clientNextSeq
                    sSeqFin = serverSeq
                }
                val ackOnly = PacketUtils.buildTcpIpv4Packet(
                    dstIp, dstPort, srcIp, srcPort,
                    sSeqFin, ackFin,
                    0x10, 65535
                )
                writeRawTun(ackOnly)
                clientHalfClosed = true
                shutdownOutPending = true
                scheduleDrain()
            }
        }

        private fun scheduleDrain() {
            if (!connected.get() || closed.get()) return
            if (draining.compareAndSet(false, true)) {
                tcpTxExecutor.execute {
                    try {
                        val sock = upstream
                        if (sock != null && !sock.isClosed) {
                            val os = sock.getOutputStream()
                            while (!closed.get()) {
                                val chunk = pendingWrites.poll() ?: break
                                os.write(chunk)
                            }
                            os.flush()
                            if (shutdownOutPending && pendingWrites.isEmpty() && !sock.isOutputShutdown) {
                                shutdownOutPending = false
                                runCatching { sock.shutdownOutput() }
                            }
                        }
                    } catch (_: Exception) {
                        sendRstAndClose()
                    } finally {
                        draining.set(false)
                        if (!closed.get() && connected.get() && (pendingWrites.isNotEmpty() || shutdownOutPending)) {
                            scheduleDrain()
                        }
                    }
                }
            }
        }

        private fun readLoopFromUpstream(sock: Socket) {
            val buf = ByteArray(maxTcpPayload)
            try {
                val inp = sock.getInputStream()
                while (running.get() && !closed.get()) {
                    val read = inp.read(buf)
                    if (read <= 0) break
                    lastActiveMs = System.currentTimeMillis()
                    val chunk = buf.copyOf(read)
                    val sSeq: Long
                    val ackVal: Long
                    synchronized(seqLock) {
                        sSeq = serverSeq
                        ackVal = clientNextSeq
                        serverSeq = (serverSeq + read.toLong()) and 0xFFFFFFFFL
                    }
                    val dataPkt = PacketUtils.buildTcpIpv4Packet(
                        dstIp, dstPort, srcIp, srcPort,
                        sSeq, ackVal,
                        0x18, 65535,
                        chunk, read
                    )
                    writeToTunRx(dataPkt, isControl = false)
                }
            } catch (_: Exception) {
            } finally {
                if (!closed.get()) {
                    val sSeq: Long
                    val ackVal: Long
                    synchronized(seqLock) {
                        sSeq = serverSeq
                        ackVal = clientNextSeq
                        serverSeq = (serverSeq + 1L) and 0xFFFFFFFFL
                    }
                    val fin = PacketUtils.buildTcpIpv4Packet(
                        dstIp, dstPort, srcIp, srcPort,
                        sSeq, ackVal,
                        0x11, 65535
                    )
                    writeRawTun(fin)
                    close()
                }
            }
        }

        fun sendRstAndClose() {
            if (closed.compareAndSet(false, true)) {
                val sSeq: Long
                val ackVal: Long
                synchronized(seqLock) {
                    sSeq = serverSeq
                    ackVal = clientNextSeq
                    outOfOrder.clear()
                }
                val rst = PacketUtils.buildTcpIpv4Packet(
                    dstIp, dstPort, srcIp, srcPort,
                    sSeq, ackVal,
                    0x14, 0
                )
                writeRawTun(rst)
                pendingWrites.clear()
                runCatching { upstream?.close() }
                tcpFlows.remove(key)
            }
        }

        fun close() {
            if (closed.compareAndSet(false, true)) {
                synchronized(seqLock) {
                    outOfOrder.clear()
                }
                pendingWrites.clear()
                runCatching { upstream?.close() }
                tcpFlows.remove(key)
            }
        }
    }

    fun start(fd: FileDescriptor) {
        running.set(true)
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)

        NetManipulatorState.onPlayResumed = {
            if (teleportBurstQueue.isNotEmpty()) {
                flushTeleportBurst()
            }
        }

        startTunWriterLoop(output)

        scheduler.scheduleAtFixedRate({
            if (!running.get()) return@scheduleAtFixedRate
            val mode = NetManipulatorState.checkTimerExpiry()
            if (mode == NetActionMode.PLAY && teleportBurstQueue.isNotEmpty()) {
                flushTeleportBurst()
            }
            val down = bytesDown.getAndSet(0L)
            val up = bytesUp.getAndSet(0L)
            NetManipulatorState.updateTelemetry {
                it.copy(
                    downBytesPerSec = down,
                    upBytesPerSec = up,
                    totalBlocked = BlocklistEngine.totalBlocked.get(),
                    heldPackets = NetManipulatorState.heldPacketsCount.get(),
                    netAction = mode,
                    remainingCountdownMs = NetManipulatorState.remainingMs(),
                    livePingMs = lastPingMs.get(),
                    activeUdpFlows = udpFlows.size,
                    activeTcpFlows = tcpFlows.size,
                    tunWriteErrors = tunWriteErrors.get(),
                    protectErrors = protectErrors.get()
                )
            }
        }, 1, 1, TimeUnit.SECONDS)

        scheduler.scheduleAtFixedRate({
            if (!running.get()) return@scheduleAtFixedRate
            measureLivePing()
        }, 1, 3, TimeUnit.SECONDS)

        scheduler.scheduleAtFixedRate({
            if (!running.get()) return@scheduleAtFixedRate
            cleanupIdleFlows()
        }, 20, 20, TimeUnit.SECONDS)

        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            val packetBuf = ByteArray(32768)
            while (running.get()) {
                try {
                    val len = input.read(packetBuf)
                    if (len < 0) break
                    if (len == 0) continue
                    bytesUp.addAndGet(len.toLong())
                    val version = (packetBuf[0].toInt() ushr 4) and 0x0F
                    if (version == 6) {
                        if (prefs.blockIpv6Leak) {
                            val icmp6 = PacketUtils.buildIcmpv6UnreachablePacket(packetBuf.copyOf(len))
                            if (icmp6 != null) writeRawTun(icmp6)
                        }
                        continue
                    }
                    if (version != 4 || len < 20) continue
                    val copy = packetBuf.copyOf(len)
                    handleTxPacket(copy)
                } catch (_: InterruptedIOException) {
                    if (!running.get()) break
                } catch (_: Exception) {
                    if (!running.get()) break
                    try { Thread.sleep(8) } catch (_: InterruptedException) { break }
                }
            }
        }, "MahiruTunReader").start()
    }

    private fun startTunWriterLoop(output: FileOutputStream) {
        val t = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            while (running.get()) {
                try {
                    val pkt = tunWriteQueue.poll(150L, TimeUnit.MILLISECONDS) ?: continue
                    try {
                        output.write(pkt)
                        bytesDown.addAndGet(pkt.size.toLong())
                    } catch (_: Exception) {
                        tunWriteErrors.incrementAndGet()
                    }
                } catch (_: InterruptedException) {
                    if (!running.get()) break
                }
            }
        }, "MahiruTunWriter").apply { isDaemon = true }
        tunWriterThread = t
        t.start()
    }

    private fun measureLivePing() {
        val targets = listOf(Pair("1.1.1.1", 443), Pair("8.8.8.8", 53))
        for ((host, port) in targets) {
            val t0 = System.currentTimeMillis()
            val ok = try {
                Socket().use { s ->
                    if (!vpnService.protect(s)) {
                        protectErrors.incrementAndGet()
                        return@use false
                    }
                    s.connect(InetSocketAddress(host, port), 1200)
                    true
                }
            } catch (_: Exception) {
                false
            }
            if (ok) {
                val ms = (System.currentTimeMillis() - t0).toInt().coerceIn(5, 999)
                lastPingMs.set(ms)
                return
            }
        }
        lastPingMs.set(-1)
    }

    private fun handleTxPacket(pkt: ByteArray) {
        val ihl = (pkt[0].toInt() and 0x0F) * 4
        if (pkt.size < ihl + 8) return
        val fragField = PacketUtils.readU16(pkt, 6)
        if ((fragField and 0x1FFF) != 0) return

        val proto = pkt[9].toInt() and 0xFF
        val dstPort = PacketUtils.readU16(pkt, ihl + 2)

        if (proto == 17 && dstPort == 53) {
            handleDnsUdpPacket(pkt, ihl)
            return
        }

        val isControlTcp = if (proto == 6 && pkt.size >= ihl + 20) {
            val dataOffset = ((pkt[ihl + 12].toInt() ushr 4) and 0x0F) * 4
            val flags = pkt[ihl + 13].toInt() and 0xFF
            val hasPayload = (ihl + dataOffset) < pkt.size
            !hasPayload && ((flags and 0x04) != 0 || (flags and 0x01) != 0)
        } else false

        val action = NetManipulatorState.checkTimerExpiry()
        val dir = NetManipulatorState.direction.get()
        val affectsTx = dir == NetDirection.BOTH || dir == NetDirection.TX_ONLY

        if (affectsTx && action != NetActionMode.PLAY && !isControlTcp) {
            when (action) {
                NetActionMode.FREEZE -> {
                    NetManipulatorState.heldPacketsCount.incrementAndGet()
                    return
                }
                NetActionMode.TELEPORT -> {
                    NetManipulatorState.heldPacketsCount.incrementAndGet()
                    if (teleportBurstQueue.size < 160) {
                        teleportBurstQueue.add { dispatchNormalTx(pkt, ihl, proto) }
                    }
                    return
                }
                NetActionMode.FAKE_LAG -> {
                    val loss = NetManipulatorState.packetLossPercent.get()
                    if (loss > 0 && Random.nextInt(100) < loss) {
                        NetManipulatorState.heldPacketsCount.incrementAndGet()
                        return
                    }
                    val baseDelay = NetManipulatorState.fakeLagMs.get().toLong()
                    val delay = baseDelay + Random.nextLong(0, (baseDelay / 4L).coerceAtLeast(50L))
                    if (pendingDelayTasks.get() < 420) {
                        val epoch = NetManipulatorState.lagEpoch.get()
                        pendingDelayTasks.incrementAndGet()
                        scheduler.schedule({
                            pendingDelayTasks.decrementAndGet()
                            if (running.get() && NetManipulatorState.lagEpoch.get() == epoch) {
                                dispatchNormalTx(pkt, ihl, proto)
                            }
                        }, delay, TimeUnit.MILLISECONDS)
                    } else {
                        NetManipulatorState.heldPacketsCount.incrementAndGet()
                    }
                    return
                }
                NetActionMode.PLAY -> Unit
            }
        }

        if (teleportBurstQueue.isNotEmpty()) {
            flushTeleportBurst()
        }
        dispatchNormalTx(pkt, ihl, proto)
    }

    private fun flushTeleportBurst() {
        var count = 0
        while (count < 160) {
            val task = teleportBurstQueue.poll() ?: break
            task()
            count++
        }
    }

    private fun dispatchNormalTx(pkt: ByteArray, ihl: Int, proto: Int) {
        when (proto) {
            17 -> handleUdpPacket(pkt, ihl)
            6 -> handleTcpPacket(pkt, ihl)
        }
    }

    private fun handleDnsUdpPacket(pkt: ByteArray, ihl: Int) {
        val srcIp = pkt.copyOfRange(12, 16)
        val dstIp = pkt.copyOfRange(16, 20)
        val srcPort = PacketUtils.readU16(pkt, ihl)
        val dstPort = PacketUtils.readU16(pkt, ihl + 2)
        val payloadOff = ihl + 8
        val payloadLen = pkt.size - payloadOff
        if (payloadLen <= 12) return

        if (prefs.blockIpv6Leak && PacketUtils.isDnsAaaaQuery(pkt, payloadOff, payloadLen)) {
            val emptyResp = PacketUtils.buildEmptyNoErrorDnsResponse(pkt, payloadOff, payloadLen)
            if (emptyResp != null) {
                val reply = PacketUtils.buildUdpIpv4Packet(dstIp, dstPort, srcIp, srcPort, emptyResp)
                writeRawTun(reply)
                return
            }
        }

        val domain = PacketUtils.extractDnsQueryDomain(pkt, payloadOff, payloadLen)
        if (domain != null) {
            val blockedReason = BlocklistEngine.shouldBlock(domain, prefs)
            if (blockedReason != null) {
                val nx = PacketUtils.buildNxDomainResponse(pkt, payloadOff, payloadLen)
                val reply = PacketUtils.buildUdpIpv4Packet(dstIp, dstPort, srcIp, srcPort, nx)
                writeRawTun(reply)
                return
            }
            val cached = dnsCache[domain]
            if (cached != null && System.currentTimeMillis() - cached.first < 180_000L) {
                val respCopy = cached.second.copyOf()
                respCopy[0] = pkt[payloadOff]
                respCopy[1] = pkt[payloadOff + 1]
                val reply = PacketUtils.buildUdpIpv4Packet(dstIp, dstPort, srcIp, srcPort, respCopy)
                writeRawTun(reply)
                return
            }
        }

        val queryPayload = pkt.copyOfRange(payloadOff, pkt.size)
        dnsExecutor.execute {
            val now = System.currentTimeMillis()
            val candidateResolvers = if (vpnMode == VpnMode.DIRECT_WIFI && prefs.gameLowLatency) {
                listOf(prefs.dnsProvider.primary) + carrierDnsServers + listOf(prefs.dnsProvider.secondary, "1.1.1.1", "8.8.8.8")
            } else {
                listOf(prefs.dnsProvider.primary, prefs.dnsProvider.secondary) + carrierDnsServers + listOf("1.1.1.1", "8.8.8.8")
            }
            val resolvers = candidateResolvers.distinct().filter { (dnsSkipUntilMs[it] ?: 0L) < now }
            val orderedResolvers = if (resolvers.isEmpty()) listOf("1.1.1.1", "8.8.8.8") else resolvers

            for ((idx, dnsIp) in orderedResolvers.withIndex()) {
                if (!running.get()) return@execute
                try {
                    val ds = DatagramSocket()
                    if (!vpnService.protect(ds)) {
                        protectErrors.incrementAndGet()
                        ds.close()
                        continue
                    }
                    ds.soTimeout = if (idx == 0) 900 else 750
                    ds.use { s ->
                        val target = InetAddress.getByName(dnsIp)
                        s.send(DatagramPacket(queryPayload, queryPayload.size, target, 53))
                        val recvBuf = ByteArray(1500)
                        val dp = DatagramPacket(recvBuf, recvBuf.size)
                        s.receive(dp)
                        val dnsResp = recvBuf.copyOf(dp.length)
                        dnsFailCounts[dnsIp] = 0
                        if (domain != null && dnsCache.size < 512) {
                            dnsCache[domain] = Pair(System.currentTimeMillis(), dnsResp)
                        }
                        val reply = PacketUtils.buildUdpIpv4Packet(dstIp, dstPort, srcIp, srcPort, dnsResp)
                        writeRawTun(reply)
                        return@execute
                    }
                } catch (_: Exception) {
                    val fails = (dnsFailCounts[dnsIp] ?: 0) + 1
                    dnsFailCounts[dnsIp] = fails
                    if (fails >= 2) {
                        dnsSkipUntilMs[dnsIp] = System.currentTimeMillis() + 60_000L
                    }
                }
            }

            val dohUrls = listOfNotNull(
                tunnelConfig?.customDohUrl?.takeIf { it.startsWith("https://") },
                prefs.dnsProvider.dohUrl,
                "https://cloudflare-dns.com/dns-query",
                "https://dns.google/dns-query"
            ).distinct()
            val mediaType = "application/dns-message".toMediaType()
            for (dohUrl in dohUrls) {
                if (!running.get()) return@execute
                try {
                    val req = Request.Builder()
                        .url(dohUrl)
                        .header("Accept", "application/dns-message")
                        .post(queryPayload.toRequestBody(mediaType))
                        .build()
                    dohClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.size >= 12) {
                                bytes[0] = queryPayload[0]
                                bytes[1] = queryPayload[1]
                                if (domain != null && dnsCache.size < 512) {
                                    dnsCache[domain] = Pair(System.currentTimeMillis(), bytes)
                                }
                                val reply = PacketUtils.buildUdpIpv4Packet(dstIp, dstPort, srcIp, srcPort, bytes)
                                writeRawTun(reply)
                                return@execute
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun getOrCreateUdpFlow(srcPort: Int, srcIp: ByteArray): UdpFlow? {
        val existing = udpFlows[srcPort]
        if (existing != null && !existing.closed.get() && !existing.socket.isClosed) {
            return existing
        }
        synchronized(udpCreateLock) {
            val recheck = udpFlows[srcPort]
            if (recheck != null && !recheck.closed.get() && !recheck.socket.isClosed) {
                return recheck
            }
            if (udpFlows.size >= maxUdpFlows) {
                val oldest = udpFlows.values.minByOrNull { it.lastActiveMs }
                if (oldest != null) {
                    udpFlows.remove(oldest.srcPort)
                    oldest.close()
                }
            }
            return try {
                val ds = DatagramSocket()
                if (!vpnService.protect(ds)) {
                    protectErrors.incrementAndGet()
                    runCatching { ds.close() }
                    return null
                }
                runCatching {
                    ds.reuseAddress = true
                    ds.receiveBufferSize = 262144
                    ds.sendBufferSize = 262144
                    ds.soTimeout = 10_000
                }
                val flow = UdpFlow(srcPort, srcIp, ds)
                udpFlows[srcPort] = flow
                startUdpReceiverLoop(flow)
                flow
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun startUdpReceiverLoop(flow: UdpFlow) {
        udpRxPool.execute {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            val buf = ByteArray(16384)
            val dp = DatagramPacket(buf, buf.size)
            try {
                while (running.get() && !flow.closed.get() && !flow.socket.isClosed) {
                    try {
                        dp.length = buf.size
                        flow.socket.receive(dp)
                        val n = dp.length
                        if (n <= 0) continue
                        val remoteIp = PacketUtils.extractIpv4Address(dp.address) ?: continue
                        flow.lastActiveMs = System.currentTimeMillis()
                        val reply = PacketUtils.buildUdpIpv4Packet(
                            remoteIp, dp.port,
                            flow.srcIp, flow.srcPort,
                            buf, n
                        )
                        writeToTunRx(reply, isControl = false)
                    } catch (_: SocketTimeoutException) {
                        if (System.currentTimeMillis() - flow.lastActiveMs > 90_000L) break
                    } catch (_: Exception) {
                        break
                    }
                }
            } finally {
                udpFlows.remove(flow.srcPort, flow)
                flow.close()
            }
        }
    }

    private fun handleUdpPacket(pkt: ByteArray, ihl: Int) {
        val srcIp = pkt.copyOfRange(12, 16)
        val dstIp = pkt.copyOfRange(16, 20)
        val srcPort = PacketUtils.readU16(pkt, ihl)
        val dstPort = PacketUtils.readU16(pkt, ihl + 2)
        val payloadOff = ihl + 8
        val payloadLen = pkt.size - payloadOff
        if (payloadLen <= 0) return
        val payload = pkt.copyOfRange(payloadOff, pkt.size)

        udpTxExecutor.execute {
            if (!running.get()) return@execute
            val flow = getOrCreateUdpFlow(srcPort, srcIp) ?: return@execute
            flow.lastActiveMs = System.currentTimeMillis()
            runCatching {
                val target = InetAddress.getByAddress(dstIp)
                flow.socket.send(DatagramPacket(payload, payload.size, target, dstPort))
            }
        }
    }

    private fun handleTcpPacket(pkt: ByteArray, ihl: Int) {
        if (pkt.size < ihl + 20) return
        val srcIp = pkt.copyOfRange(12, 16)
        val dstIp = pkt.copyOfRange(16, 20)
        val srcPort = PacketUtils.readU16(pkt, ihl)
        val dstPort = PacketUtils.readU16(pkt, ihl + 2)
        val seq = PacketUtils.readU32(pkt, ihl + 4)
        val dataOffset = ((pkt[ihl + 12].toInt() ushr 4) and 0x0F) * 4
        val flags = pkt[ihl + 13].toInt() and 0xFF
        val payloadOff = ihl + dataOffset
        val payload = if (payloadOff < pkt.size) pkt.copyOfRange(payloadOff, pkt.size) else null

        val key = "$srcPort->${PacketUtils.ipBytesToString(dstIp, 0)}:$dstPort"
        val isSyn = (flags and 0x02) != 0 && (flags and 0x10) == 0

        if (isSyn) {
            val existing = tcpFlows[key]
            if (existing != null && !existing.closed.get() && existing.clientIsn == seq) {
                existing.resendSynAckIfReady()
                return
            }
            existing?.close()
            if (tcpFlows.size >= maxTcpFlows) {
                val victim = tcpFlows.values
                    .filter { it.clientHalfClosed || System.currentTimeMillis() - it.lastActiveMs > 20_000L }
                    .minByOrNull { it.lastActiveMs }
                    ?: tcpFlows.values.minByOrNull { it.lastActiveMs }
                victim?.close()
            }
            val flow = TcpFlow(key, srcIp, srcPort, dstIp, dstPort, seq)
            tcpFlows[key] = flow
            flow.startConnect()
        } else {
            val flow = tcpFlows[key] ?: return
            flow.onClientPacket(flags, seq, payload)
        }
    }

    private fun writeToTunRx(pkt: ByteArray, isControl: Boolean) {
        val action = NetManipulatorState.checkTimerExpiry()
        val dir = NetManipulatorState.direction.get()
        val affectsRx = dir == NetDirection.BOTH || dir == NetDirection.RX_ONLY

        if (affectsRx && action != NetActionMode.PLAY && !isControl) {
            when (action) {
                NetActionMode.FREEZE -> {
                    NetManipulatorState.heldPacketsCount.incrementAndGet()
                    return
                }
                NetActionMode.TELEPORT -> {
                    NetManipulatorState.heldPacketsCount.incrementAndGet()
                    return
                }
                NetActionMode.FAKE_LAG -> {
                    val loss = NetManipulatorState.packetLossPercent.get()
                    if (loss > 0 && Random.nextInt(100) < loss) {
                        NetManipulatorState.heldPacketsCount.incrementAndGet()
                        return
                    }
                    val baseDelay = NetManipulatorState.fakeLagMs.get().toLong()
                    val delay = baseDelay + Random.nextLong(0, (baseDelay / 4L).coerceAtLeast(50L))
                    if (pendingDelayTasks.get() < 420) {
                        val epoch = NetManipulatorState.lagEpoch.get()
                        pendingDelayTasks.incrementAndGet()
                        scheduler.schedule({
                            pendingDelayTasks.decrementAndGet()
                            if (running.get() && NetManipulatorState.lagEpoch.get() == epoch) {
                                writeRawTun(pkt)
                            }
                        }, delay, TimeUnit.MILLISECONDS)
                    } else {
                        NetManipulatorState.heldPacketsCount.incrementAndGet()
                    }
                    return
                }
                NetActionMode.PLAY -> Unit
            }
        }
        writeRawTun(pkt)
    }

    private fun writeRawTun(pkt: ByteArray) {
        if (!running.get()) return
        val version = (pkt[0].toInt() ushr 4) and 0x0F
        val frames = if (version == 4 && pkt.size > tunMtu) {
            PacketUtils.fragmentIpv4Packet(pkt, tunMtu)
        } else {
            listOf(pkt)
        }
        for (frame in frames) {
            if (!tunWriteQueue.offer(frame)) {
                tunWriteErrors.incrementAndGet()
            }
        }
    }

    private fun cleanupIdleFlows() {
        val now = System.currentTimeMillis()
        udpFlows.entries.removeIf { (_, flow) ->
            if (now - flow.lastActiveMs > 90_000L || flow.closed.get()) {
                flow.close()
                true
            } else false
        }
        tcpFlows.entries.removeIf { (_, flow) ->
            val maxIdle = if (flow.clientHalfClosed) 20_000L else 240_000L
            if (now - flow.lastActiveMs > maxIdle || flow.closed.get()) {
                flow.close()
                true
            } else false
        }
        if (dnsCache.size > 480) {
            dnsCache.clear()
        }
    }

    fun stop() {
        running.set(false)
        NetManipulatorState.onPlayResumed = null
        teleportBurstQueue.clear()
        tunWriteQueue.clear()
        tunWriterThread?.interrupt()
        tunWriterThread = null
        udpFlows.values.forEach { it.close() }
        udpFlows.clear()
        tcpFlows.values.forEach { it.close() }
        tcpFlows.clear()
        runCatching { scheduler.shutdownNow() }
        runCatching { dnsExecutor.shutdownNow() }
        runCatching { udpTxExecutor.shutdownNow() }
        runCatching { udpRxPool.shutdownNow() }
        runCatching { tcpConnectExecutor.shutdownNow() }
        runCatching { tcpTxExecutor.shutdownNow() }
        runCatching { tcpReaderPool.shutdownNow() }
        runCatching { dohClient.connectionPool.evictAll() }
        runCatching { dohClient.dispatcher.executorService.shutdown() }
    }
}
