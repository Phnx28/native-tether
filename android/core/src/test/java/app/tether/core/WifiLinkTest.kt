package app.tether.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiLinkTest {
    @Test
    fun wifiUpgradesBleAndBleNeverEvictsWifi() {
        assertTrue(TransportRank.shouldReplace("gatt", "l2cap"))
        assertTrue(TransportRank.shouldReplace("l2cap", "wifi"))
        assertTrue(TransportRank.shouldReplace("gatt", "wifi"))
        assertTrue(TransportRank.shouldReplace("wifi", "wifi"))
        assertTrue(TransportRank.shouldReplace("l2cap", "l2cap"))

        assertFalse(TransportRank.shouldReplace("wifi", "l2cap"))
        assertFalse(TransportRank.shouldReplace("wifi", "gatt"))
        assertFalse(TransportRank.shouldReplace("l2cap", "gatt"))
    }

    @Test
    fun shortFingerprintMatchesHexAndCaseInsensitively() {
        val kp = P256.generate()
        val pub = P256.encode(kp.public)
        val fp = WifiLink.shortFingerprint(pub)
        assertEquals(8, fp.length)
        assertTrue(fp.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(WifiLink.matchesFingerprint(fp, fp.uppercase()))
        assertFalse(WifiLink.matchesFingerprint(fp, "deadbeef"))
        assertFalse(WifiLink.matchesFingerprint(null, fp))
        assertEquals("TetherBridge-$fp", WifiLink.serviceName(pub))
    }

    @Test
    fun endpointRoundTripsAndRejectsInvalidInput() {
        val ep = WifiLink.parseEndpoint(WifiLink.formatEndpoint("192.168.100.54", 47821))
        assertEquals(WifiEndpoint("192.168.100.54", 47821), ep)
        assertNull(WifiLink.parseEndpoint("192.168.100.54"))
        assertNull(WifiLink.parseEndpoint(":47821"))
        assertNull(WifiLink.parseEndpoint("host:99999"))
        assertNull(WifiLink.parseEndpoint("host:0"))
        assertNull(WifiLink.parseEndpoint(""))
    }
}
