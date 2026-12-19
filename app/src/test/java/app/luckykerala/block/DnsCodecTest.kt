package app.luckykerala.block

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsCodecTest {
    @Test
    fun detectsBlockedQuery() {
        val blocked = DnsCodec.buildQuery("www.luckykerala.in", 1)
        val allowed = DnsCodec.buildQuery("example.com", 1)
        assertTrue(DnsCodec.isBlockedQuery(blocked))
        assertFalse(DnsCodec.isBlockedQuery(allowed))
        assertEquals("www.luckykerala.in", DnsCodec.questions(blocked).single().name)
    }

    @Test
    fun nxDomainKeepsQuestionAndSetsRcode() {
        val query = DnsCodec.buildQuery("api.luckykerala.in", 28, 0x2222)
        val response = DnsCodec.nxDomain(query)
        assertEquals(0x22, response[0].toInt() and 0xff)
        assertEquals(0x22, response[1].toInt() and 0xff)
        assertEquals(0x83, response[3].toInt() and 0xff)
        assertEquals(0, Checksums.read16(response, 6))
        assertEquals("api.luckykerala.in", DnsCodec.questions(response).single().name)
    }

    @Test
    fun readsAddressRecords() {
        val query = DnsCodec.buildQuery("luckykerala.in", 1, 0x1111)
        val response = query.copyOf(query.size + 16)
        response[2] = 0x81.toByte()
        response[3] = 0x80.toByte()
        response[7] = 1
        var offset = query.size
        response[offset] = 0xc0.toByte()
        response[offset + 1] = 0x0c
        Checksums.write16(response, offset + 2, 1)
        Checksums.write16(response, offset + 4, 1)
        response[offset + 11] = 4
        response[offset + 12] = 88.toByte()
        response[offset + 13] = 198.toByte()
        response[offset + 14] = 111.toByte()
        response[offset + 15] = 188.toByte()
        val addresses = DnsCodec.readAddresses(response)
        assertEquals(1, addresses.size)
        assertEquals(88, addresses[0][0].toInt() and 0xff)
        assertEquals(198, addresses[0][1].toInt() and 0xff)
        assertEquals(111, addresses[0][2].toInt() and 0xff)
        assertEquals(188, addresses[0][3].toInt() and 0xff)
    }
}
