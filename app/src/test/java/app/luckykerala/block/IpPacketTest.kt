package app.luckykerala.block

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.InetAddress

class IpPacketTest {
    @Test
    fun buildsIpv4DnsResponseWithValidChecksums() {
        val queryPayload = DnsCodec.buildQuery("luckykerala.in", 1)
        val request = ipv4Udp(
            source = InetAddress.getByName("10.7.0.2").address,
            dest = InetAddress.getByName("10.7.0.1").address,
            sourcePort = 43210,
            destPort = 53,
            payload = queryPayload
        )
        val parsed = IpPacket.parseUdp(request, request.size)
        assertNotNull(parsed)
        val responsePayload = DnsCodec.nxDomain(queryPayload)
        val response = IpPacket.buildUdpResponse(parsed!!, responsePayload)
        val reparsed = IpPacket.parseUdp(response, response.size)
        assertNotNull(reparsed)
        assertEquals(53, reparsed!!.sourcePort)
        assertEquals(43210, reparsed.destPort)
        assertArrayEquals(InetAddress.getByName("10.7.0.1").address, reparsed.sourceAddress)
        assertArrayEquals(responsePayload, reparsed.payload)
        assertEquals(0, Checksums.internet(response, 0, 20))
    }

    private fun ipv4Udp(
        source: ByteArray,
        dest: ByteArray,
        sourcePort: Int,
        destPort: Int,
        payload: ByteArray
    ): ByteArray {
        val datagram = IpPacket.UdpDatagram(
            version = 4,
            sourceAddress = dest,
            destAddress = source,
            sourcePort = destPort,
            destPort = sourcePort,
            payload = payload,
            packet = ByteArray(0)
        )
        return IpPacket.buildUdpResponse(datagram, payload)
    }
}
