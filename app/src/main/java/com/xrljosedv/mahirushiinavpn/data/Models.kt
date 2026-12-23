package com.xrljosedv.mahirushiinavpn.data

enum class ProxyProtocol(val label: String) {
    SOCKS5("SOCKS5"),
    SOCKS4("SOCKS4"),
    HTTP("HTTP"),
    HTTPS("HTTPS"),
    VPNGATE("VPNGate"),
    DIRECT_SHIELD("DirectShield")
}

enum class VpnMode {
    PROXY_VPN,
    DIRECT_WIFI
}

enum class NetActionMode(val label: String) {
    PLAY("PLAY"),
    FREEZE("CONGELADO"),
    FAKE_LAG("FAKE LAG"),
    TELEPORT("TELEPORT")
}

enum class NetDirection(val label: String) {
    BOTH("TX+RX"),
    TX_ONLY("Solo TX"),
    RX_ONLY("Solo RX")
}

enum class DnsProvider(val label: String, val primary: String, val secondary: String, val dohUrl: String) {
    CLOUDFLARE_FAST("Cloudflare Gaming", "1.1.1.1", "1.0.0.1", "https://cloudflare-dns.com/dns-query"),
    GOOGLE_FAST("Google Gaming", "8.8.8.8", "8.8.4.4", "https://dns.google/dns-query"),
    ADGUARD_FAMILY("AdGuard Family", "94.140.14.15", "94.140.15.16", "https://family.adguard-dns.com/dns-query"),
    ADGUARD_ADS("AdGuard Ads", "94.140.14.14", "94.140.15.15", "https://dns.adguard-dns.com/dns-query"),
    CLOUDFLARE_FAMILY("Cloudflare Family", "1.1.1.3", "1.0.0.3", "https://family.cloudflare-dns.com/dns-query"),
    MULLVAD_FAMILY("Mullvad Family", "194.242.2.6", "194.242.2.5", "https://family.dns.mullvad.net/dns-query"),
    QUAD9("Quad9 Security", "9.9.9.9", "149.112.112.112", "https://dns.quad9.net/dns-query")
}

data class ProxyNode(
    val id: String,
    val host: String,
    val port: Int,
    val protocol: ProxyProtocol,
    val countryCode: String,
    val countryName: String,
    val source: String,
    val pingMs: Int = 999,
    val isRegionalFallback: Boolean = false,
    val fallbackNote: String = "",
    val anonymity: String = "Anónimo",
    val verified: Boolean = false
) {
    fun displayAddress(): String = if (protocol == ProxyProtocol.DIRECT_SHIELD) host else "$host:$port"
}

data class CountryInfo(
    val code: String,
    val nameEs: String,
    val continent: String,
    val flag: String,
    val isStreamingZeroAds: Boolean = false
)

data class LiveTelemetry(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val vpnMode: VpnMode = VpnMode.PROXY_VPN,
    val activeNode: ProxyNode? = null,
    val downBytesPerSec: Long = 0L,
    val upBytesPerSec: Long = 0L,
    val totalBlocked: Long = 0L,
    val heldPackets: Long = 0L,
    val connectedSinceMs: Long = 0L,
    val statusText: String = "Desconectado",
    val netAction: NetActionMode = NetActionMode.PLAY,
    val remainingCountdownMs: Long = 0L,
    val proxyBypassed: Boolean = false,
    val livePingMs: Int = -1,
    val activeUdpFlows: Int = 0,
    val activeTcpFlows: Int = 0,
    val tunWriteErrors: Long = 0L,
    val protectErrors: Long = 0L
)
