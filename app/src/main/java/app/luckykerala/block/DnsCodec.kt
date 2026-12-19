package app.luckykerala.block

object DnsCodec {
    data class Question(val name: String, val type: Int, val clazz: Int)

    fun questions(payload: ByteArray): List<Question> {
        if (payload.size < 12) return emptyList()
        val count = Checksums.read16(payload, 4)
        val result = ArrayList<Question>(count)
        var offset = 12
        repeat(count) {
            val parsed = readName(payload, offset) ?: return result
            offset = parsed.second
            if (offset + 4 > payload.size) return result
            val type = Checksums.read16(payload, offset)
            val clazz = Checksums.read16(payload, offset + 2)
            result.add(Question(parsed.first, type, clazz))
            offset += 4
        }
        return result
    }

    fun isBlockedQuery(payload: ByteArray): Boolean {
        return questions(payload).any { DomainBlocker.isBlocked(it.name) }
    }

    fun nxDomain(query: ByteArray): ByteArray {
        if (query.size < 12) return query
        var questionEnd = 12
        val count = Checksums.read16(query, 4)
        repeat(count) {
            val parsed = readName(query, questionEnd) ?: return query.copyOf()
            questionEnd = parsed.second + 4
            if (questionEnd > query.size) return query.copyOf()
        }
        val response = query.copyOf(questionEnd)
        // QR=1, RD copied, RA=1, RCODE=3 (NXDOMAIN)
        val rd = query[2].toInt() and 0x01
        response[2] = (0x80 or rd).toByte()
        response[3] = 0x83.toByte()
        response[6] = 0
        response[7] = 0
        response[8] = 0
        response[9] = 0
        response[10] = 0
        response[11] = 0
        return response
    }

    fun buildQuery(host: String, type: Int, id: Int = 0x1234): ByteArray {
        val labels = DomainBlocker.normalize(host).split('.').filter { it.isNotEmpty() }
        val nameSize = labels.sumOf { it.length + 1 } + 1
        val packet = ByteArray(12 + nameSize + 4)
        Checksums.write16(packet, 0, id)
        packet[2] = 0x01 // RD
        packet[5] = 0x01 // QDCOUNT
        var offset = 12
        for (label in labels) {
            packet[offset] = label.length.toByte()
            offset += 1
            val bytes = label.toByteArray(Charsets.US_ASCII)
            System.arraycopy(bytes, 0, packet, offset, bytes.size)
            offset += bytes.size
        }
        packet[offset] = 0
        offset += 1
        Checksums.write16(packet, offset, type)
        Checksums.write16(packet, offset + 2, 1)
        return packet
    }

    fun readAddresses(response: ByteArray): List<ByteArray> {
        if (response.size < 12) return emptyList()
        val questions = Checksums.read16(response, 4)
        val answers = Checksums.read16(response, 6) + Checksums.read16(response, 8) + Checksums.read16(response, 10)
        var offset = 12
        repeat(questions) {
            val parsed = readName(response, offset) ?: return emptyList()
            offset = parsed.second + 4
            if (offset > response.size) return emptyList()
        }
        val addresses = ArrayList<ByteArray>()
        repeat(answers) {
            val parsed = readName(response, offset) ?: return addresses
            offset = parsed.second
            if (offset + 10 > response.size) return addresses
            val type = Checksums.read16(response, offset)
            val rdLength = Checksums.read16(response, offset + 8)
            offset += 10
            if (offset + rdLength > response.size) return addresses
            if ((type == 1 && rdLength == 4) || (type == 28 && rdLength == 16)) {
                addresses.add(response.copyOfRange(offset, offset + rdLength))
            }
            offset += rdLength
        }
        return addresses
    }

    fun readName(payload: ByteArray, start: Int): Pair<String, Int>? {
        val labels = ArrayList<String>()
        var offset = start
        var jumped = false
        var end = start
        var jumps = 0
        while (offset < payload.size) {
            val length = payload[offset].toInt() and 0xff
            if (length == 0) {
                if (!jumped) end = offset + 1
                return labels.joinToString(".") to end
            }
            if (length and 0xc0 == 0xc0) {
                if (offset + 1 >= payload.size) return null
                val pointer = ((length and 0x3f) shl 8) or (payload[offset + 1].toInt() and 0xff)
                if (!jumped) end = offset + 2
                jumped = true
                offset = pointer
                jumps += 1
                if (jumps > 10) return null
                continue
            }
            if (length and 0xc0 != 0) return null
            offset += 1
            if (offset + length > payload.size) return null
            labels.add(String(payload, offset, length, Charsets.US_ASCII))
            offset += length
            if (!jumped) end = offset
        }
        return null
    }
}
