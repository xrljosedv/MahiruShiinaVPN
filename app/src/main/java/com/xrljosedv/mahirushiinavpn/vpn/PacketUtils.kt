package com.xrljosedv.mahirushiinavpn.vpn

import java.net.InetAddress

object PacketUtils {
    fun ipBytesToString(data: ByteArray, offset: Int): String {
        return "${data[offset].toInt() and 0xFF}.${data[offset + 1].toInt() and 0xFF}.${data[offset + 2].toInt() and 0xFF}.${data[offset + 3].toInt() and 0xFF}"
    }

    fun readU16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    fun readU32(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }

    fun tcpSeqDiff(a: Long, b: Long): Int {
        return ((a - b) and 0xFFFFFFFFL).toInt()
    }

    fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    fun writeU32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value ushr 24) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }

    fun ipv4Checksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + len
        while (i + 1 < end) {
            sum += readU16(buf, i)
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun transportChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        segment: ByteArray,
        segOffset: Int,
        segLen: Int
    ): Int {
        var sum = 0L
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += protocol.toLong()
        sum += segLen.toLong()

        var i = segOffset
        val end = segOffset + segLen
        while (i + 1 < end) {
            sum += readU16(segment, i)
            i += 2
        }
        if (i < end) {
            sum += (segment[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun icmpv6Checksum(
        srcIp6: ByteArray,
        dstIp6: ByteArray,
        icmpPayload: ByteArray,
        icmpOffset: Int,
        icmpLen: Int
    ): Int {
        var sum = 0L
        var i = 0
        while (i < 16) {
            sum += readU16(srcIp6, i)
            sum += readU16(dstIp6, i)
            i += 2
        }
        sum += ((icmpLen ushr 16) and 0xFFFF).toLong()
        sum += (icmpLen and 0xFFFF).toLong()
        sum += 58L

        i = icmpOffset
        val end = icmpOffset + icmpLen
        while (i + 1 < end) {
            sum += readU16(icmpPayload, i)
            i += 2
        }
        if (i < end) {
            sum += (icmpPayload[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun buildIcmpv6UnreachablePacket(origIpv6: ByteArray): ByteArray? {
        if (origIpv6.size < 40) return null
        val srcOrig = origIpv6.copyOfRange(8, 24)
        val dstOrig = origIpv6.copyOfRange(24, 40)
        val nextHdr = origIpv6[6].toInt() and 0xFF
        if (nextHdr == 58) return null
        val quotedLen = minOf(origIpv6.size, 256)
        val icmpLen = 8 + quotedLen
        val out = ByteArray(40 + icmpLen)

        out[0] = 0x60.toByte()
        writeU16(out, 4, icmpLen)
        out[6] = 58.toByte()
        out[7] = 64.toByte()
        System.arraycopy(dstOrig, 0, out, 8, 16)
        System.arraycopy(srcOrig, 0, out, 24, 16)

        out[40] = 1.toByte()
        out[41] = 0.toByte()
        writeU16(out, 42, 0)
        writeU32(out, 44, 0L)
        System.arraycopy(origIpv6, 0, out, 48, quotedLen)
        val csum = icmpv6Checksum(dstOrig, srcOrig, out, 40, icmpLen)
        writeU16(out, 42, csum)
        return out
    }

    fun buildUdpIpv4Packet(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        payload: ByteArray,
        payloadLen: Int = payload.size
    ): ByteArray {
        val totalLen = 20 + 8 + payloadLen
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x45.toByte()
        pkt[1] = 0
        writeU16(pkt, 2, totalLen)
        writeU16(pkt, 4, (System.nanoTime() and 0xFFFF).toInt())
        pkt[6] = 0
        pkt[7] = 0
        pkt[8] = 64
        pkt[9] = 17
        System.arraycopy(srcIp, 0, pkt, 12, 4)
        System.arraycopy(dstIp, 0, pkt, 16, 4)
        writeU16(pkt, 10, ipv4Checksum(pkt, 0, 20))

        writeU16(pkt, 20, srcPort)
        writeU16(pkt, 22, dstPort)
        writeU16(pkt, 24, 8 + payloadLen)
        writeU16(pkt, 26, 0)
        System.arraycopy(payload, 0, pkt, 28, payloadLen)
        val udpSum = transportChecksum(srcIp, dstIp, 17, pkt, 20, 8 + payloadLen)
        writeU16(pkt, 26, if (udpSum == 0) 0xFFFF else udpSum)
        return pkt
    }

    fun fragmentIpv4Packet(pkt: ByteArray, mtu: Int): List<ByteArray> {
        if (pkt.size <= mtu || pkt.size < 20) return listOf(pkt)
        val ihl = (pkt[0].toInt() and 0x0F) * 4
        if (ihl < 20 || pkt.size <= ihl || mtu <= ihl + 8) return listOf(pkt)
        val maxFragPayload = ((mtu - ihl) / 8) * 8
        if (maxFragPayload <= 0) return listOf(pkt)
        val origPayloadLen = pkt.size - ihl
        val out = ArrayList<ByteArray>((origPayloadLen / maxFragPayload) + 1)
        var offsetBytes = 0
        while (offsetBytes < origPayloadLen) {
            val chunkLen = minOf(maxFragPayload, origPayloadLen - offsetBytes)
            val more = (offsetBytes + chunkLen) < origPayloadLen
            val frag = ByteArray(ihl + chunkLen)
            System.arraycopy(pkt, 0, frag, 0, ihl)
            writeU16(frag, 2, ihl + chunkLen)
            val flagsAndOffset = (if (more) 0x2000 else 0x0000) or ((offsetBytes / 8) and 0x1FFF)
            writeU16(frag, 6, flagsAndOffset)
            writeU16(frag, 10, 0)
            writeU16(frag, 10, ipv4Checksum(frag, 0, ihl))
            System.arraycopy(pkt, ihl + offsetBytes, frag, ihl, chunkLen)
            out.add(frag)
            offsetBytes += chunkLen
        }
        return out
    }

    fun buildTcpIpv4Packet(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        seqNum: Long,
        ackNum: Long,
        flags: Int,
        window: Int,
        payload: ByteArray? = null,
        payloadLen: Int = payload?.size ?: 0,
        tcpOptions: ByteArray? = null
    ): ByteArray {
        val optLen = tcpOptions?.size ?: 0
        val tcpHeaderLen = 20 + optLen
        val totalLen = 20 + tcpHeaderLen + payloadLen
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x45.toByte()
        pkt[1] = 0
        writeU16(pkt, 2, totalLen)
        writeU16(pkt, 4, (System.nanoTime() and 0xFFFF).toInt())
        pkt[6] = 0x40.toByte()
        pkt[7] = 0
        pkt[8] = 64
        pkt[9] = 6
        System.arraycopy(srcIp, 0, pkt, 12, 4)
        System.arraycopy(dstIp, 0, pkt, 16, 4)
        writeU16(pkt, 10, ipv4Checksum(pkt, 0, 20))

        writeU16(pkt, 20, srcPort)
        writeU16(pkt, 22, dstPort)
        writeU32(pkt, 24, seqNum and 0xFFFFFFFFL)
        writeU32(pkt, 28, ackNum and 0xFFFFFFFFL)
        pkt[32] = (((tcpHeaderLen / 4) and 0x0F) shl 4).toByte()
        pkt[33] = (flags and 0xFF).toByte()
        writeU16(pkt, 34, window.coerceIn(1024, 65535))
        writeU16(pkt, 36, 0)
        writeU16(pkt, 38, 0)
        if (tcpOptions != null && optLen > 0) {
            System.arraycopy(tcpOptions, 0, pkt, 40, optLen)
        }
        if (payload != null && payloadLen > 0) {
            System.arraycopy(payload, 0, pkt, 20 + tcpHeaderLen, payloadLen)
        }
        val tcpSum = transportChecksum(srcIp, dstIp, 6, pkt, 20, tcpHeaderLen + payloadLen)
        writeU16(pkt, 36, tcpSum)
        return pkt
    }

    fun buildMssOption(mss: Int): ByteArray {
        val safeMss = mss.coerceIn(536, 1460)
        return byteArrayOf(0x02, 0x04, ((safeMss ushr 8) and 0xFF).toByte(), (safeMss and 0xFF).toByte())
    }

    private fun findQuestionEndAndType(dnsPayload: ByteArray, offset: Int, length: Int): Pair<Int, Int>? {
        if (length < 17) return null
        val qdCount = readU16(dnsPayload, offset + 4)
        if (qdCount != 1) return null
        var pos = offset + 12
        val end = offset + length
        var safety = 0
        while (pos < end && safety < 64) {
            val labelLen = dnsPayload[pos].toInt() and 0xFF
            if (labelLen == 0) {
                val qTypePos = pos + 1
                if (qTypePos + 4 > end) return null
                val qType = readU16(dnsPayload, qTypePos)
                return Pair(qTypePos + 4, qType)
            }
            if ((labelLen and 0xC0) != 0) return null
            pos += 1 + labelLen
            safety++
        }
        return null
    }

    fun isDnsAaaaQuery(dnsPayload: ByteArray, offset: Int, length: Int): Boolean {
        val info = findQuestionEndAndType(dnsPayload, offset, length) ?: return false
        return info.second == 28
    }

    fun buildEmptyNoErrorDnsResponse(query: ByteArray, offset: Int, length: Int): ByteArray? {
        val info = findQuestionEndAndType(query, offset, length) ?: return null
        val respLen = (info.first - offset).coerceIn(12, length)
        val resp = ByteArray(respLen)
        System.arraycopy(query, offset, resp, 0, respLen)
        val rd = resp[2].toInt() and 0x01
        resp[2] = (0x80 or rd).toByte()
        resp[3] = 0x80.toByte()
        writeU16(resp, 4, 1)
        writeU16(resp, 6, 0)
        writeU16(resp, 8, 0)
        writeU16(resp, 10, 0)
        return resp
    }

    fun extractDnsQueryDomain(dnsPayload: ByteArray, offset: Int, length: Int): String? {
        if (length < 13) return null
        val sb = StringBuilder()
        var pos = offset + 12
        val end = offset + length
        var safety = 0
        while (pos < end && safety < 64) {
            val labelLen = dnsPayload[pos].toInt() and 0xFF
            if (labelLen == 0) break
            if ((labelLen and 0xC0) != 0) break
            pos++
            if (pos + labelLen > end) break
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                sb.append(dnsPayload[pos + i].toInt().toChar())
            }
            pos += labelLen
            safety++
        }
        return sb.toString().ifBlank { null }
    }

    fun buildNxDomainResponse(query: ByteArray, offset: Int, length: Int): ByteArray {
        val resp = ByteArray(length)
        System.arraycopy(query, offset, resp, 0, length)
        resp[2] = ((resp[2].toInt() and 0xFF) or 0x81).toByte()
        resp[3] = 0x83.toByte()
        resp[6] = 0
        resp[7] = 0
        resp[8] = 0
        resp[9] = 0
        resp[10] = 0
        resp[11] = 0
        return resp
    }

    fun extractIpv4Address(addr: InetAddress?): ByteArray? {
        val raw = addr?.address ?: return null
        if (raw.size == 4) return raw
        if (raw.size == 16) {
            var isMapped = true
            for (i in 0..9) {
                if (raw[i].toInt() != 0) {
                    isMapped = false
                    break
                }
            }
            if (isMapped && (raw[10].toInt() and 0xFF) == 0xFF && (raw[11].toInt() and 0xFF) == 0xFF) {
                return raw.copyOfRange(12, 16)
            }
        }
        return null
    }

    fun ipv4StringToBytes(ip: String): ByteArray {
        return runCatching { InetAddress.getByName(ip).address }.getOrElse { byteArrayOf(8, 8, 8, 8) }
    }
}
