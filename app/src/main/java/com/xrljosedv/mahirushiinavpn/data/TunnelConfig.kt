package com.xrljosedv.mahirushiinavpn.data

import android.util.Base64
import org.json.JSONObject

data class CustomTunnelConfig(
    val enabled: Boolean = false,
    val profileName: String = "Plantilla Estándar",
    val countryCode: String = "PE",
    val operatorName: String = "Genérico / Wi-Fi",
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val serverHost: String = "",
    val serverPort: Int = 80,
    val sniHost: String = "",
    val useTlsSni: Boolean = false,
    val useWebSocket: Boolean = false,
    val payloadTemplate: String = "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]",
    val userAgent: String = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36",
    val customMtu: Int = 1380,
    val customDohUrl: String = ""
) {
    fun buildHttpPayload(dstIp: String, dstPort: Int): String {
        val target = "$dstIp:$dstPort"
        val hostHeader = sniHost.trim().ifBlank { target }
        val baseTemplate = payloadTemplate.trim().ifBlank {
            "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]"
        }
        var rendered = baseTemplate
            .replace("[host_port]", target)
            .replace("[host]", hostHeader)
            .replace("[sni]", hostHeader)
            .replace("[ua]", userAgent.ifBlank { "MahiruShiinaVPN/2.2" })
            .replace("[protocol]", "HTTP/1.1")
            .replace("[cr]", "\r")
            .replace("[lf]", "\n")
            .replace("[crlf]", "\r\n")
            .replace("\\r\\n", "\r\n")
            .replace("\\n", "\r\n")
        if (useWebSocket && !rendered.contains("Upgrade:", ignoreCase = true)) {
            rendered = rendered.trimEnd('\r', '\n') +
                "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n"
        }
        if (!rendered.endsWith("\r\n\r\n")) {
            rendered = rendered.trimEnd('\r', '\n') + "\r\n\r\n"
        }
        return rendered
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("profileName", profileName)
        put("countryCode", countryCode)
        put("operatorName", operatorName)
        put("protocol", protocol.name)
        put("serverHost", serverHost)
        put("serverPort", serverPort)
        put("sniHost", sniHost)
        put("useTlsSni", useTlsSni)
        put("useWebSocket", useWebSocket)
        put("payloadTemplate", payloadTemplate)
        put("userAgent", userAgent)
        put("customMtu", customMtu)
        put("customDohUrl", customDohUrl)
    }

    fun toShareCode(): String {
        val bytes = toJson().toString().toByteArray(Charsets.UTF_8)
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
        return "mahiru://$encoded"
    }

    companion object {
        fun fromJson(o: JSONObject): CustomTunnelConfig = CustomTunnelConfig(
            enabled = o.optBoolean("enabled", false),
            profileName = o.optString("profileName", "Plantilla"),
            countryCode = o.optString("countryCode", "PE"),
            operatorName = o.optString("operatorName", "Genérico"),
            protocol = runCatching { ProxyProtocol.valueOf(o.optString("protocol", "HTTP")) }
                .getOrDefault(ProxyProtocol.HTTP),
            serverHost = o.optString("serverHost", ""),
            serverPort = o.optInt("serverPort", 80).coerceIn(1, 65535),
            sniHost = o.optString("sniHost", ""),
            useTlsSni = o.optBoolean("useTlsSni", false),
            useWebSocket = o.optBoolean("useWebSocket", false),
            payloadTemplate = o.optString(
                "payloadTemplate",
                "CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]"
            ),
            userAgent = o.optString("userAgent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"),
            customMtu = o.optInt("customMtu", 1380).coerceIn(1280, 1500),
            customDohUrl = o.optString("customDohUrl", "")
        )

        fun fromShareCode(raw: String): CustomTunnelConfig? {
            val clean = raw.trim()
            val payload = if (clean.startsWith("mahiru://", ignoreCase = true)) {
                clean.substringAfter("://")
            } else {
                clean
            }
            return runCatching {
                val jsonText = if (payload.startsWith("{")) {
                    payload
                } else {
                    String(Base64.decode(payload, Base64.URL_SAFE or Base64.DEFAULT), Charsets.UTF_8)
                }
                fromJson(JSONObject(jsonText))
            }.getOrNull()
        }
    }
}

data class OperatorTemplate(
    val countryCode: String,
    val countryLabel: String,
    val operatorName: String,
    val modeLabel: String,
    val defaultProtocol: ProxyProtocol,
    val defaultPort: Int,
    val useTlsSni: Boolean,
    val useWebSocket: Boolean,
    val payloadTemplate: String,
    val mtu: Int = 1380,
    val note: String
)
