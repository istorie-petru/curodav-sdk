package org.curodav.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingTest {
    @Test fun aLinkAsksFirstAndNamesTheServer() = assertEquals(
        PairingLink.Ask("https://curodav.example"), pairingLink(null, "curodav://pair?url=https%3A%2F%2Fcurodav.example&token=cdv_a", "sound"))
    @Test fun aConnectedAppRefusesALink() {
        val now = Connection("https://curodav.example", "cdv_a")
        assertEquals(PairingLink.Refuse, pairingLink(now, "curodav://pair?url=https%3A%2F%2Fother.example&token=cdv_b", "sound"))
        assertNull(pairingLink(now, "https://other.example", "sound"))
    }
    @Test fun readsThePairingLink() = assertEquals(
        Connection("http://192.168.1.5:8000", "cdv_a-B_9"),
        pairingConnection("curodav://pair?url=http%3A%2F%2F192.168.1.5%3A8000&token=cdv_a-B_9"),
    )

    @Test fun refusesAnythingElse() {
        assertNull(pairingConnection("https://example.org"))
        assertNull(pairingConnection("curodav://pair?url=file%3A%2F%2F%2Fx&token=cdv_a"))
        assertNull(pairingConnection("curodav://pair?url=https%3A%2F%2Fx&token="))
        assertNull(pairingConnection("curodav://pair?url=%zz&token=cdv_a"))
    }

    @Test fun aLinkForAllAppsGivesEachAppOnlyItsOwnToken() {
        val link = "curodav://pair-all?url=https%3A%2F%2Fcurodav.example&files=cdv_f&notes=cdv_n&sound=cdv_s"
        assertEquals(Connection("https://curodav.example", "cdv_n"), pairingConnection(link, "notes"))
        assertNull(pairingConnection(link, "pineart"))
        assertEquals(mapOf("files" to "cdv_f", "notes" to "cdv_n", "sound" to "cdv_s"), pairingTokens(link))
        assertEquals(Connection("http://192.168.1.5:8000", "cdv_a"), pairingConnection("curodav://pair?url=http%3A%2F%2F192.168.1.5%3A8000&token=cdv_a", "notes"))
        assertEquals(emptyMap<String, String>(), pairingTokens("curodav://pair?url=x&token=cdv_a"))
    }
}
