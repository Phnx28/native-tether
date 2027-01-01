package app.tether.core

/**
 * Shared constants and pure decision logic for the near-range Wi-Fi LAN / Hotspot transport.
 *
 * The wire format inside the TCP stream is identical to BLE L2CAP/GATT (P-256 handshake + AES-GCM
 * framed records from [RecordReader] / [SecureSession]), with `TCP_NODELAY` enabled so Opus frames
 * leave immediately without Nagle batching.
 */
object WifiLink {
    const val SERVICE_TYPE = "_tether-bridge._tcp."
    const val SERVICE_NAME_PREFIX = "TetherBridge-"
    const val DEFAULT_TCP_PORT = 47821
    const val TXT_VERSION = "v"
    const val TXT_FINGERPRINT = "fp"
    const val PROTOCOL_VERSION = "1"
    const val PREF_ENABLED = "wifi_link"
    const val CONNECT_TIMEOUT_MS = 3_500
    const val HANDSHAKE_TIMEOUT_MS = 8_000L
    const val SO_TIMEOUT_MS = 120_000
    const val STALE_WIFI_MS = 15_000L
    const val MAX_CONCURRENT_CONNS = 4

    /** First 8 lowercase hex chars of SHA-256(staticPubKey), used only to filter mDNS discovery. */
    fun shortFingerprint(staticPublicKey: ByteArray): String =
        Bytes.hex(P256.sha256(staticPublicKey)).substring(0, 8)

    fun serviceName(staticPublicKey: ByteArray): String =
        SERVICE_NAME_PREFIX + shortFingerprint(staticPublicKey)

    fun matchesFingerprint(expected: String?, candidate: String?): Boolean {
        if (expected.isNullOrBlank() || candidate.isNullOrBlank()) return false
        return expected.equals(candidate, ignoreCase = true)
    }

    fun formatEndpoint(host: String, port: Int): String = "$host:$port"

    fun parseEndpoint(raw: String?): WifiEndpoint? {
        if (raw.isNullOrBlank()) return null
        val sep = raw.lastIndexOf(':')
        if (sep <= 0 || sep >= raw.lastIndex) return null
        val host = raw.substring(0, sep).trim()
        val port = raw.substring(sep + 1).trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        return WifiEndpoint(host, port)
    }
}

data class WifiEndpoint(val host: String, val port: Int, val fingerprint: String? = null)

/**
 * Bearer preference order for the same paired peer. Higher rank wins on concurrent connects so a
 * live Wi-Fi link is never evicted by a background BLE reconnect, while BLE seamlessly upgrades to
 * Wi-Fi when both phones join the same LAN or hotspot. A stale Wi-Fi session (no bytes received
 * for [WifiLink.STALE_WIFI_MS]) is evicted by any authenticated reconnect from the same peer key.
 */
enum class TransportRank(val label: String, val rank: Int) {
    GATT("gatt", 1),
    L2CAP("l2cap", 2),
    WIFI("wifi", 3);

    companion object {
        fun of(label: String): TransportRank? = entries.firstOrNull { it.label == label }

        fun rankOf(label: String): Int = of(label)?.rank ?: 0

        fun shouldReplace(existingLabel: String, incomingLabel: String, existingIdleMs: Long = 0L): Boolean {
            if (existingLabel == incomingLabel) return true
            if (existingLabel == WIFI.label && existingIdleMs >= WifiLink.STALE_WIFI_MS) return true
            return rankOf(incomingLabel) >= rankOf(existingLabel)
        }
    }
}
