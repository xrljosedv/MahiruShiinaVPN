package com.xrljosedv.mahirushiinavpn.data

object OperatorPresets {
    private const val PAYLOAD_CONNECT = "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]"
    private const val PAYLOAD_WS = "GET / HTTP/1.1[crlf]Host: [host][crlf]User-Agent: [ua][crlf]Connection: Upgrade[crlf]Upgrade: websocket[crlf][crlf]"
    private const val PAYLOAD_SPLIT = "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]X-Online-Host: [host][crlf]Proxy-Connection: Keep-Alive[crlf][crlf]"
    private const val PAYLOAD_HEAD = "HEAD / HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]CONNECT [host_port] HTTP/1.1[crlf][crlf]"

    val all: List<OperatorTemplate> = listOf(
        OperatorTemplate("PE", "🇵🇪 Perú", "Bitel", "WS + CDN (Plantilla)", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Ingresa tu servidor proxy/WS y host SNI propio."),
        OperatorTemplate("PE", "🇵🇪 Perú", "Entel", "SSL/SNI 443 (Plantilla)", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1360, "Plantilla TLS 443 configurable con tu servidor."),
        OperatorTemplate("PE", "🇵🇪 Perú", "Claro", "HTTP Split 80/8080", ProxyProtocol.HTTP, 80, false, true, PAYLOAD_SPLIT, 1380, "Compatible con cabeceras X-Online-Host / WS."),
        OperatorTemplate("PE", "🇵🇪 Perú", "Movistar", "WS / DoH 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla WebSocket + MTU 1360 estable."),
        OperatorTemplate("MX", "🇲🇽 México", "Telcel", "SSL/WS 443 (Plantilla)", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Configura tu servidor propio y host."),
        OperatorTemplate("MX", "🇲🇽 México", "Movistar", "HTTP CONNECT 80", ProxyProtocol.HTTP, 80, false, false, PAYLOAD_CONNECT, 1380, "Plantilla básica HTTP Keep-Alive."),
        OperatorTemplate("MX", "🇲🇽 México", "AT&T", "SSL/SNI 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1380, "Configura puerto 443 o 8443."),
        OperatorTemplate("MX", "🇲🇽 México", "Bait", "WebSocket 80/443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Opcional MTU 1320 en redes saturadas."),
        OperatorTemplate("CO", "🇨🇴 Colombia", "Claro", "WS + Host Header", ProxyProtocol.HTTP, 80, false, true, PAYLOAD_SPLIT, 1380, "Ingresa tu proxy/CDN autorizado."),
        OperatorTemplate("CO", "🇨🇴 Colombia", "Movistar", "SSL/SNI 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1360, "Plantilla TLS con SNI editable."),
        OperatorTemplate("CO", "🇨🇴 Colombia", "Tigo", "HTTP/WS 8080", ProxyProtocol.HTTP, 8080, false, true, PAYLOAD_WS, 1380, "Prueba puertos 80, 443 u 8080."),
        OperatorTemplate("CO", "🇨🇴 Colombia", "WOM", "HEAD + CONNECT", ProxyProtocol.HTTP, 80, false, false, PAYLOAD_HEAD, 1360, "Cabecera doble editable."),
        OperatorTemplate("AR", "🇦🇷 Argentina", "Claro", "SSL/WS 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla TLS/WS personalizable."),
        OperatorTemplate("AR", "🇦🇷 Argentina", "Personal", "HTTP Split 80", ProxyProtocol.HTTP, 80, false, false, PAYLOAD_SPLIT, 1380, "Compatible con proxy HTTP propio."),
        OperatorTemplate("AR", "🇦🇷 Argentina", "Movistar", "SOCKS5 1080", ProxyProtocol.SOCKS5, 1080, false, false, PAYLOAD_CONNECT, 1380, "Para servidores SOCKS5 públicos o propios."),
        OperatorTemplate("CL", "🇨🇱 Chile", "Entel", "SSL/SNI 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1360, "Usa tu dominio/servidor TLS."),
        OperatorTemplate("CL", "🇨🇱 Chile", "Movistar", "WebSocket 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla CDN/WS editable."),
        OperatorTemplate("CL", "🇨🇱 Chile", "Claro", "HTTP 80/8080", ProxyProtocol.HTTP, 80, false, true, PAYLOAD_SPLIT, 1380, "Plantilla HTTP Keep-Alive."),
        OperatorTemplate("CL", "🇨🇱 Chile", "WOM", "SSL/WS 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "MTU optimizado para datos móviles."),
        OperatorTemplate("BR", "🇧🇷 Brasil", "Vivo", "WS + TLS 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla personalizable para Brasil."),
        OperatorTemplate("BR", "🇧🇷 Brasil", "Claro", "HTTP Split 80", ProxyProtocol.HTTP, 80, false, true, PAYLOAD_SPLIT, 1380, "Ingresa proxy/host válido."),
        OperatorTemplate("BR", "🇧🇷 Brasil", "TIM", "SSL/SNI 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1360, "TLS directo con SNI editable."),
        OperatorTemplate("EC", "🇪🇨 Ecuador", "Claro / Movistar / CNT", "WS/SSL 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla multipropósito para Ecuador."),
        OperatorTemplate("BO", "🇧🇴 Bolivia", "Entel / Tigo / Viva", "WS/SSL 443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Plantilla editable para Bolivia."),
        OperatorTemplate("VE", "🇻🇪 Venezuela", "Digitel / Movistar", "SOCKS5 / WS", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Configurable con tu proxy o servidor."),
        OperatorTemplate("GT", "🇬🇹 Centroamérica", "Tigo / Claro / Kolbi", "HTTP/WS 80-443", ProxyProtocol.HTTPS, 443, true, true, PAYLOAD_WS, 1360, "Para GT, HN, SV, NI, CR, PA y DO."),
        OperatorTemplate("ES", "🇪🇸 España", "Movistar / Vodafone / Orange / Digi", "SOCKS5 / HTTPS 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1400, "Alta velocidad en redes 4G/5G y fibra."),
        OperatorTemplate("US", "🇺🇸 EE.UU.", "T-Mobile / AT&T / Verizon", "TLS 443 / DoH", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1400, "Compatible con DoH y SNI personalizado."),
        OperatorTemplate("XX", "🌐 Global", "Wi-Fi Público / Escuela / Hotspot", "Bypass Puerto 443", ProxyProtocol.HTTPS, 443, true, false, PAYLOAD_CONNECT, 1320, "MTU bajo 1320 + DoH Cloudflare para Wi-Fi restringido."),
        OperatorTemplate("XX", "🌐 Global", "Free Fire / Gaming (Ping Bajo)", "Directo + Cloudflare 1.1.1.1", ProxyProtocol.DIRECT_SHIELD, 53, false, false, PAYLOAD_CONNECT, 1380, "Ruta directa UDP NIO sin proxy lento para evitar 999.")
    )

    fun toTunnelConfig(tpl: OperatorTemplate): CustomTunnelConfig {
        return CustomTunnelConfig(
            enabled = tpl.defaultProtocol != ProxyProtocol.DIRECT_SHIELD,
            profileName = "${tpl.countryLabel} • ${tpl.operatorName}",
            countryCode = tpl.countryCode,
            operatorName = tpl.operatorName,
            protocol = tpl.defaultProtocol,
            serverHost = "",
            serverPort = tpl.defaultPort,
            sniHost = "",
            useTlsSni = tpl.useTlsSni,
            useWebSocket = tpl.useWebSocket,
            payloadTemplate = tpl.payloadTemplate,
            customMtu = tpl.mtu,
            customDohUrl = "https://cloudflare-dns.com/dns-query"
        )
    }
}
