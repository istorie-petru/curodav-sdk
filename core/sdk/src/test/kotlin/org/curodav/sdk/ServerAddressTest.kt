package org.curodav.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test fun homeAndTailscaleAddressesMayUsePlainHttp() {
        for (host in listOf("192.168.1.113", "10.0.2.2", "172.20.0.5", "100.101.102.103", "127.0.0.1", "localhost", "nas",
            "pc.local", "box.lan", "server.home.arpa", "machine.tail1234.ts.net", "[fd7a:115c:a1e0::1]", "::1"))
            assertTrue(host, plainHttpAllowed(host))
    }

    @Test fun theInternetNeedsHttps() {
        for (host in listOf("curodav.example", "8.8.8.8", "172.32.0.1", "100.128.0.1", "192.169.0.1", "ts.net.evil.com", "2001:db8::1", ""))
            assertFalse(host, plainHttpAllowed(host))
    }

    @Test fun aTypedAddressGetsTheRightScheme() {
        assertEquals("http://192.168.1.5:8000", serverAddress(" 192.168.1.5:8000/ "))
        assertEquals("http://machine.tail1234.ts.net:8000", serverAddress("machine.tail1234.ts.net:8000"))
        assertEquals("https://curodav.example", serverAddress("curodav.example"))
        assertEquals("http://curodav.example", serverAddress("http://curodav.example"))
    }

    @Test fun onlyPublicPlainHttpIsRefused() {
        assertNull(addressProblem("http://100.64.1.2:8000"))
        assertNull(addressProblem("https://curodav.example"))
        assertNotNull(addressProblem("http://curodav.example"))
        assertNotNull(addressProblem("https://"))
        assertNotNull(addressProblem("ftp://192.168.1.5"))
    }
}
