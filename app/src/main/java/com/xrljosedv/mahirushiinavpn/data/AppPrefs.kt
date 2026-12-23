package com.xrljosedv.mahirushiinavpn.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class AppPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mahiru_vpn_v2_prefs", Context.MODE_PRIVATE)

    var vpnMode: VpnMode
        get() = runCatching { VpnMode.valueOf(prefs.getString("vpn_mode", VpnMode.PROXY_VPN.name)!!) }
            .getOrDefault(VpnMode.PROXY_VPN)
        set(value) = prefs.edit().putString("vpn_mode", value.name).apply()

    var dnsProvider: DnsProvider
        get() = runCatching { DnsProvider.valueOf(prefs.getString("dns_provider", DnsProvider.ADGUARD_FAMILY.name)!!) }
            .getOrDefault(DnsProvider.ADGUARD_FAMILY)
        set(value) = prefs.edit().putString("dns_provider", value.name).apply()

    var adblockApps: Boolean
        get() = prefs.getBoolean("adblock_apps", true)
        set(value) = prefs.edit().putBoolean("adblock_apps", value).apply()

    var blockYtSpotify: Boolean
        get() = prefs.getBoolean("block_yt_spotify", true)
        set(value) = prefs.edit().putBoolean("block_yt_spotify", value).apply()

    var antiPornGore: Boolean
        get() = prefs.getBoolean("anti_porn_gore", true)
        set(value) = prefs.edit().putBoolean("anti_porn_gore", value).apply()

    var antiMalware: Boolean
        get() = prefs.getBoolean("anti_malware", true)
        set(value) = prefs.edit().putBoolean("anti_malware", value).apply()

    var antiTrackers: Boolean
        get() = prefs.getBoolean("anti_trackers", true)
        set(value) = prefs.edit().putBoolean("anti_trackers", value).apply()

    var antiGeoTelemetry: Boolean
        get() = prefs.getBoolean("anti_geo_telemetry", true)
        set(value) = prefs.edit().putBoolean("anti_geo_telemetry", value).apply()

    var blockIpv6Leak: Boolean
        get() = prefs.getBoolean("block_ipv6_leak", true)
        set(value) = prefs.edit().putBoolean("block_ipv6_leak", value).apply()

    var dnsLeakGuard: Boolean
        get() = prefs.getBoolean("dns_leak_guard", true)
        set(value) = prefs.edit().putBoolean("dns_leak_guard", value).apply()

    var autoRotateIp: Boolean
        get() = prefs.getBoolean("auto_rotate_ip", false)
        set(value) = prefs.edit().putBoolean("auto_rotate_ip", value).apply()

    var wifiBypass: Boolean
        get() = prefs.getBoolean("wifi_bypass", true)
        set(value) = prefs.edit().putBoolean("wifi_bypass", value).apply()

    var killSwitch: Boolean
        get() = prefs.getBoolean("kill_switch", false)
        set(value) = prefs.edit().putBoolean("kill_switch", value).apply()

    var autoFailover: Boolean
        get() = prefs.getBoolean("auto_failover", true)
        set(value) = prefs.edit().putBoolean("auto_failover", value).apply()

    var ultraLiteMode: Boolean
        get() = prefs.getBoolean("ultra_lite_mode", true)
        set(value) = prefs.edit().putBoolean("ultra_lite_mode", value).apply()

    var gameLowLatency: Boolean
        get() = prefs.getBoolean("game_low_latency", true)
        set(value) = prefs.edit().putBoolean("game_low_latency", value).apply()

    var directGameBypass: Boolean
        get() = prefs.getBoolean("direct_game_bypass", false)
        set(value) = prefs.edit().putBoolean("direct_game_bypass", value).apply()

    var teleportDurationMs: Long
        get() = prefs.getLong("teleport_duration_ms", 0L)
        set(value) = prefs.edit().putLong("teleport_duration_ms", value.coerceAtLeast(0L)).apply()

    var fakeLagMsPref: Int
        get() = prefs.getInt("fake_lag_ms_pref", 1000).coerceIn(100, 2500)
        set(value) = prefs.edit().putInt("fake_lag_ms_pref", value.coerceIn(100, 2500)).apply()

    var fakeLagLossPref: Int
        get() = prefs.getInt("fake_lag_loss_pref", 45).coerceIn(5, 90)
        set(value) = prefs.edit().putInt("fake_lag_loss_pref", value.coerceIn(5, 90)).apply()

    var netDirectionPref: NetDirection
        get() = runCatching {
            NetDirection.valueOf(prefs.getString("net_direction_pref", NetDirection.BOTH.name)!!)
        }.getOrDefault(NetDirection.BOTH)
        set(value) = prefs.edit().putString("net_direction_pref", value.name).apply()

    var floatBtnSizeDp: Int
        get() = prefs.getInt("float_btn_size_dp", 44).coerceIn(34, 64)
        set(value) = prefs.edit().putInt("float_btn_size_dp", value.coerceIn(34, 64)).apply()

    var tpBtnX: Int
        get() = prefs.getInt("tp_btn_x", -1)
        set(value) = prefs.edit().putInt("tp_btn_x", value).apply()

    var tpBtnY: Int
        get() = prefs.getInt("tp_btn_y", -1)
        set(value) = prefs.edit().putInt("tp_btn_y", value).apply()

    var lagBtnX: Int
        get() = prefs.getInt("lag_btn_x", -1)
        set(value) = prefs.edit().putInt("lag_btn_x", value).apply()

    var lagBtnY: Int
        get() = prefs.getInt("lag_btn_y", -1)
        set(value) = prefs.edit().putInt("lag_btn_y", value).apply()

    fun resetFloatingButtonPositions() {
        prefs.edit()
            .remove("tp_btn_x")
            .remove("tp_btn_y")
            .remove("lag_btn_x")
            .remove("lag_btn_y")
            .apply()
    }

    var customTunnelConfig: CustomTunnelConfig
        get() {
            val raw = prefs.getString("custom_tunnel_config", null) ?: return CustomTunnelConfig()
            return runCatching { CustomTunnelConfig.fromJson(JSONObject(raw)) }
                .getOrDefault(CustomTunnelConfig())
        }
        set(value) = prefs.edit().putString("custom_tunnel_config", value.toJson().toString()).apply()

    var splitTargetPackages: Set<String>
        get() = prefs.getStringSet("split_target_packages", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("split_target_packages", value).apply()

    var customBlockedDomains: Set<String>
        get() = prefs.getStringSet("custom_blocked_domains", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("custom_blocked_domains", value).apply()

    fun addCustomBlockedDomain(domain: String) {
        val clean = domain.trim().lowercase().removePrefix("http://").removePrefix("https://").substringBefore("/")
        if (clean.contains(".")) {
            val next = customBlockedDomains.toMutableSet()
            next.add(clean)
            customBlockedDomains = next
        }
    }

    fun saveSelectedNode(node: ProxyNode) {
        prefs.edit().putString("selected_node", nodeToJson(node).toString()).apply()
        addRecentNode(node)
    }

    fun getSelectedNode(): ProxyNode? {
        val raw = prefs.getString("selected_node", null) ?: return null
        return runCatching { jsonToNode(JSONObject(raw)) }.getOrNull()
    }

    fun addRecentNode(node: ProxyNode) {
        val list = getRecentNodes().filterNot { it.id == node.id }.toMutableList()
        list.add(0, node)
        val trimmed = list.take(25)
        val arr = JSONArray()
        trimmed.forEach { arr.put(nodeToJson(it)) }
        prefs.edit().putString("recent_nodes", arr.toString()).apply()
    }

    fun getRecentNodes(): List<ProxyNode> {
        val raw = prefs.getString("recent_nodes", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { jsonToNode(arr.getJSONObject(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun addCustomNode(node: ProxyNode) {
        val list = getCustomNodes().filterNot { it.id == node.id }.toMutableList()
        list.add(0, node)
        val arr = JSONArray()
        list.take(50).forEach { arr.put(nodeToJson(it)) }
        prefs.edit().putString("custom_nodes", arr.toString()).apply()
    }

    fun getCustomNodes(): List<ProxyNode> {
        val raw = prefs.getString("custom_nodes", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { jsonToNode(arr.getJSONObject(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun saveCachedPool(nodes: List<ProxyNode>) {
        val arr = JSONArray()
        nodes.take(900).forEach { arr.put(nodeToJson(it)) }
        prefs.edit().putString("cached_pool", arr.toString()).apply()
    }

    fun getCachedPool(): List<ProxyNode> {
        val raw = prefs.getString("cached_pool", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { jsonToNode(arr.getJSONObject(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun clearPoolCache() {
        prefs.edit().remove("cached_pool").apply()
    }

    fun exportAllToJson(livePool: List<ProxyNode>): String {
        val root = JSONObject()
        root.put("app", "MahiruShiinaVPN")
        root.put("version", "2.8.0-SmallButtons")
        root.put("creator", "xrljose")
        root.put("contact", "51928619211 / xrljose105@gmail.com")
        root.put("dns", dnsProvider.name)
        val arr = JSONArray()
        livePool.take(150).forEach { arr.put(nodeToJson(it)) }
        root.put("nodes", arr)
        return root.toString(2)
    }

    private fun nodeToJson(n: ProxyNode): JSONObject = JSONObject().apply {
        put("id", n.id)
        put("host", n.host)
        put("port", n.port)
        put("protocol", n.protocol.name)
        put("countryCode", n.countryCode)
        put("countryName", n.countryName)
        put("source", n.source)
        put("pingMs", n.pingMs)
        put("isRegionalFallback", n.isRegionalFallback)
        put("fallbackNote", n.fallbackNote)
        put("anonymity", n.anonymity)
        put("verified", n.verified)
    }

    private fun jsonToNode(o: JSONObject): ProxyNode = ProxyNode(
        id = o.optString("id"),
        host = o.optString("host"),
        port = o.optInt("port", 8080),
        protocol = runCatching { ProxyProtocol.valueOf(o.optString("protocol", "HTTP")) }.getOrDefault(ProxyProtocol.HTTP),
        countryCode = o.optString("countryCode", "US"),
        countryName = o.optString("countryName", "Estados Unidos"),
        source = o.optString("source", "Cache"),
        pingMs = o.optInt("pingMs", 180),
        isRegionalFallback = o.optBoolean("isRegionalFallback", false),
        fallbackNote = o.optString("fallbackNote", ""),
        anonymity = o.optString("anonymity", "Anónimo"),
        verified = o.optBoolean("verified", false)
    )
}
