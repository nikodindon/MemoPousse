package com.nikodindon.memopousse

import com.nikodindon.memopousse.sync.SyncPolicy
import org.junit.Assert.*
import org.junit.Test

class SyncPolicyTest {
    @Test fun httpsOriginsAreCanonicalAndPrivateHostsAllowed() {
        assertEquals("https://example.net", SyncPolicy.normalizeUrl("https://EXAMPLE.net:443/", false))
        assertEquals("https://100.64.1.2:8443", SyncPolicy.normalizeUrl("https://100.64.1.2:8443", false))
        assertEquals("http://127.0.0.1:8098", SyncPolicy.normalizeUrl("http://127.0.0.1:8098", true))
    }
    @Test fun releaseRejectsAllHttpAndDebugRejectsNonLoopback() {
        for (url in listOf("http://127.0.0.1:8098", "http://example.net", "http://100.64.1.2")) {
            assertThrows(Exception::class.java) { SyncPolicy.normalizeUrl(url, false) }
        }
        for (url in listOf("http://localhost:8098", "http://127.0.0.2", "http://100.64.1.2", "http://example.net")) {
            assertThrows(Exception::class.java) { SyncPolicy.normalizeUrl(url, true) }
        }
    }
    @Test fun rejectsAmbiguousAndCredentialBearingUrls() {
        for (url in listOf("", " https://example.net", "https://a@b.net", "https://a.net/path", "https://a.net?q=x",
            "https://a.net#x", "file:///tmp/x", "https://a.net:0", "https://a.net:65536", "https://0.0.0.0",
            "https://a.net%2fx", "https://a.net\\@b.net", "https://a.net\n")) {
            assertThrows(url, Exception::class.java) { SyncPolicy.normalizeUrl(url, true) }
        }
    }
    @Test fun tokensRejectHeaderInjectionAndBackoffIsBounded() {
        assertFalse(SyncPolicy.validToken("x".repeat(31)))
        assertFalse(SyncPolicy.validToken("x".repeat(32) + "\r\nOther: value"))
        assertTrue(SyncPolicy.validToken("x".repeat(32)))
        assertEquals(30_000L, SyncPolicy.backoff(0))
        assertEquals(60_000L, SyncPolicy.backoff(1))
        assertEquals(21_600_000L, SyncPolicy.backoff(Int.MAX_VALUE))
    }
}
