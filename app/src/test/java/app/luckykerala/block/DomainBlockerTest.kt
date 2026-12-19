package app.luckykerala.block

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainBlockerTest {
    @Test
    fun blocksRootAndSubdomains() {
        assertTrue(DomainBlocker.isBlocked("luckykerala.in"))
        assertTrue(DomainBlocker.isBlocked("LUCKYKERALA.IN"))
        assertTrue(DomainBlocker.isBlocked("luckykerala.in."))
        assertTrue(DomainBlocker.isBlocked("www.luckykerala.in"))
        assertTrue(DomainBlocker.isBlocked("a.b.luckykerala.in"))
        assertTrue(DomainBlocker.isBlocked("mail.luckykerala.in"))
    }

    @Test
    fun allowsUnrelatedHosts() {
        assertFalse(DomainBlocker.isBlocked("notluckykerala.in"))
        assertFalse(DomainBlocker.isBlocked("luckykerala.in.example.com"))
        assertFalse(DomainBlocker.isBlocked("example.com"))
        assertFalse(DomainBlocker.isBlocked("kerala.in"))
    }
}
