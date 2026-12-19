package app.luckykerala.block

object IpPacket {
    const val PROTO_UDP = 17

    data class UdpDatagram(
        val version: Int,
        val sourceAddress: ByteArray,
        val destAddress: ByteArray,
        val sourcePort: Int,
        val destPort: Int,
        val payload: ByteArray,
        val packet: ByteArray
    )

    fun destAddress(packet: ByteArray, length: Int): ByteArray? {
        if (length < 1) return null
        return when (packet[0].toInt() ushr 4) {
            4 -> if (length >= 20) packet.copyOfRange(16, 20) else null
            6 -> if (length >= 40) packet.copyOfRange(24, 40) else null
            else -> null
        }
    }

    fun parseUdp(packet: ByteArray, length: Int): UdpDatagram? {
        if (length < 1) return null
        return when (packet[0].toInt() ushr 4) {
            4 -> parseIpv4Udp(packet, length)
            6 -> parseIpv6Udp(packet, length)
            else -> null
        }
    }

    fun buildUdpResponse(request: UdpDatagram, payload: ByteArray): ByteArray {
        return if (request.version == 4) {
            buildIpv4Udp(
                source = request.destAddress,
                dest = request.sourceAddress,
                sourcePort = request.destPort,
                destPort = request.sourcePort,
                payload = payload
            )
        } else {
            buildIpv6Udp(
                source = request.destAddress,
                dest = request.sourceAddress,
                sourcePort = request.destPort,
                destPort = request.sourcePort,
                payload = payload
            )
        }
    }

    private fun parseIpv4Udp(packet: ByteArray, length: Int): UdpDatagram? {
        val ihl = (packet[0].toInt() and 0x0f) * 4
        if (ihl < 20 || length < ihl + 8) return null
        if (packet[9].toInt() and 0xff != PROTO_UDP) return null
        val totalLength = Checksums.read16(packet, 2).coerceAtMost(length)
        val udpLength = Checksums.read16(packet, ihl + 4)
        if (udpLength < 8 || ihl + udpLength > totalLength) return null
        val payloadOffset = ihl + 8
        val payloadLength = udpLength - 8
        return UdpDatagram(
            version = 4,
            sourceAddress = packet.copyOfRange(12, 16),
            destAddress = packet.copyOfRange(16, 20),
            sourcePort = Checksums.read16(packet, ihl),
            destPort = Checksums.read16(packet, ihl + 2),
            payload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength),
            packet = packet.copyOf(length)
        )
    }

    private fun parseIpv6Udp(packet: ByteArray, length: Int): UdpDatagram? {
        if (length < 48) return null
        if (packet[6].toInt() and 0xff != PROTO_UDP) return null
        val payloadLength = Checksums.read16(packet, 4)
        val udpLength = Checksums.read16(packet, 44)
        if (udpLength < 8 || 40 + udpLength > length || payloadLength < udpLength) return null
        return UdpDatagram(
            version = 6,
            sourceAddress = packet.copyOfRange(8, 24),
            destAddress = packet.copyOfRange(24, 40),
            sourcePort = Checksums.read16(packet, 40),
            destPort = Checksums.read16(packet, 42),
            payload = packet.copyOfRange(48, 48 + udpLength - 8),
            packet = packet.copyOf(length)
        )
    }

    private fun buildIpv4Udp(
        source: ByteArray,
        dest: ByteArray,
        sourcePort: Int,
        destPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLength = 8 + payload.size
        val total = 20 + udpLength
        val packet = ByteArray(total)
        packet[0] = 0x45
        Checksums.write16(packet, 2, total)
        packet[8] = 64
        packet[9] = PROTO_UDP.toByte()
        System.arraycopy(source, 0, packet, 12, 4)
        System.arraycopy(dest, 0, packet, 16, 4)
        Checksums.write16(packet, 10, Checksums.internet(packet, 0, 20))
        Checksums.write16(packet, 20, sourcePort)
        Checksums.write16(packet, 22, destPort)
        Checksums.write16(packet, 24, udpLength)
        System.arraycopy(payload, 0, packet, 28, payload.size)
        var udpChecksum = Checksums.internet(packet, 20, udpLength, ipv4Pseudo(source, dest, udpLength))
        if (udpChecksum == 0) udpChecksum = 0xffff
        Checksums.write16(packet, 26, udpChecksum)
        return packet
    }

    private fun buildIpv6Udp(
        source: ByteArray,
        dest: ByteArray,
        sourcePort: Int,
        destPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLength = 8 + payload.size
        val packet = ByteArray(40 + udpLength)
        packet[0] = 0x60
        Checksums.write16(packet, 4, udpLength)
        packet[6] = PROTO_UDP.toByte()
        packet[7] = 64
        System.arraycopy(source, 0, packet, 8, 16)
        System.arraycopy(dest, 0, packet, 24, 16)
        Checksums.write16(packet, 40, sourcePort)
        Checksums.write16(packet, 42, destPort)
        Checksums.write16(packet, 44, udpLength)
        System.arraycopy(payload, 0, packet, 48, payload.size)
        var udpChecksum = Checksums.internet(packet, 40, udpLength, ipv6Pseudo(source, dest, udpLength))
        if (udpChecksum == 0) udpChecksum = 0xffff
        Checksums.write16(packet, 46, udpChecksum)
        return packet
    }

    private fun ipv4Pseudo(source: ByteArray, dest: ByteArray, udpLength: Int): Long {
        var sum = 0L
        sum += Checksums.read16(source, 0) + Checksums.read16(source, 2)
        sum += Checksums.read16(dest, 0) + Checksums.read16(dest, 2)
        sum += PROTO_UDP + udpLength
        return sum
    }

    private fun ipv6Pseudo(source: ByteArray, dest: ByteArray, udpLength: Int): Long {
        var sum = 0L
        var i = 0
        while (i < 16) {
            sum += Checksums.read16(source, i)
            sum += Checksums.read16(dest, i)
            i += 2
        }
        sum += udpLength
        sum += PROTO_UDP
        return sum
    }
}
