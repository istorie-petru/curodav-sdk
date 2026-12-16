package org.curodav.sdk

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashesTest {
    @Test fun `the app is named by its package`() {
        assertEquals("sound", Crashes.appName("org.curodav.sound"))
        assertEquals("plack", Crashes.appName("org.curodav.plack.debug"))
    }

    @Test fun `a crash keeps its stack, cut to the server's limit, and reads back`() {
        val error = IllegalStateException("boom", RuntimeException("x".repeat(40_000)))
        val report = Crashes.report("sound", "6.5.5.0 Focșani", "Google Pixel 7, Android 15", Instant.parse("2026-12-16T07:00:00Z"), error)
        assertTrue(report.trace.startsWith("java.lang.IllegalStateException: boom"))
        assertEquals(Crashes.MAX_TRACE, report.trace.length)
        assertEquals(report, Crashes.read(Crashes.write(report)))
        assertTrue(Crashes.body(listOf(report)).startsWith("{\"reports\":[{\"app\":\"sound\""))
        assertNull(Crashes.read("not json"))
    }

    @Test fun `a freeze puts the main thread first`() {
        val dump = "----- pid 1 -----\n\n\"Signal Catcher\" daemon\n  at x\n\n\"main\" prio=5 tid=1 Native\n  at org.curodav.sound.music.Picks.daily(Picks.kt:80)\n"
        val text = Crashes.frozen(dump)
        assertTrue(text.startsWith("App not responding\n\"main\" prio=5"))
        assertTrue("Signal Catcher" in text)
    }
}
