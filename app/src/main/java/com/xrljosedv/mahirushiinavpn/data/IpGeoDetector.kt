package com.xrljosedv.mahirushiinavpn.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class GeoInfo(
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val city: String = "",
    val isp: String = "",
    val timezone: String = "",
    val isProxy: Boolean = false
)

class IpGeoDetector(context: Context, private val client: OkHttpClient) {
    private val prefs = context.applicationContext.getSharedPreferences("mahiru_ip_geo_cache", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val memCache = ConcurrentHashMap<String, GeoInfo>()
    @Volatile
    private var ipApiCooldownUntilMs = 0L

    init {
        runCatching {
            val raw = prefs.getString("cache_map", null)
            if (!raw.isNullOrBlank()) {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val ip = keys.next()
                    val v = obj.optString(ip)
                    if (v.length >= 2) {
                        val parts = v.split("|")
                        val cc = parts[0].uppercase().take(2)
                        val city = parts.getOrNull(1).orEmpty()
                        val isp = parts.getOrNull(2).orEmpty()
                        memCache[ip] = GeoInfo(ip, cc, WorldCountries.findByCode(cc).nameEs, city, isp)
                    }
                }
            }
        }
    }

    private fun saveCache() {
        runCatching {
            val obj = JSONObject()
            val entries = memCache.entries.toList().takeLast(1400)
            for ((ip, g) in entries) {
                obj.put(ip, "${g.countryCode}|${g.city}|${g.isp}")
            }
            prefs.edit().putString("cache_map", obj.toString()).apply()
        }
    }

    fun getCachedCountry(ip: String): GeoInfo? = memCache[ip]

    fun enrichNodesBatch(nodes: List<ProxyNode>, maxBatches: Int = 3): List<ProxyNode> {
        val unknownIps = nodes
            .asSequence()
            .filter { it.countryCode == "XX" || it.countryCode == "ZZ" || it.countryCode.length != 2 }
            .map { it.host }
            .filter { it.count { c -> c == '.' } == 3 }
            .distinct()
            .toList()

        val toQuery = unknownIps.filter { !memCache.containsKey(it) }.take(maxBatches * 100)
        if (toQuery.isNotEmpty()) {
            val now = System.currentTimeMillis()
            if (now >= ipApiCooldownUntilMs) {
                val chunks = toQuery.chunked(100)
                val mediaType = "application/json".toMediaType()
                for (chunk in chunks) {
                    val ok = queryIpApiBatch(chunk, mediaType)
                    if (!ok) break
                }
                saveCache()
            }
            val stillMissing = toQuery.filter { !memCache.containsKey(it) }.take(12)
            for (ip in stillMissing) {
                val found = lookupFreeIpApi(ip)
                if (found != null) memCache[ip] = found
            }
            if (stillMissing.isNotEmpty()) saveCache()
        }

        return nodes.map { node ->
            if (node.countryCode == "XX" || node.countryCode == "ZZ" || node.countryCode.length != 2) {
                val info = memCache[node.host]
                if (info != null && info.countryCode.length == 2 && info.countryCode != "XX") {
                    val wc = WorldCountries.findByCode(info.countryCode)
                    val note = if (info.isp.isNotBlank()) "${node.source} • ${info.isp.take(18)}" else node.source
                    node.copy(
                        countryCode = info.countryCode,
                        countryName = wc.nameEs,
                        anonymity = if (info.city.isNotBlank()) info.city else node.anonymity,
                        source = note
                    )
                } else node
            } else node
        }
    }

    private fun queryIpApiBatch(ips: List<String>, mediaType: okhttp3.MediaType): Boolean {
        return try {
            val bodyJson = gson.toJson(ips)
            val req = Request.Builder()
                .url("http://ip-api.com/batch?fields=status,countryCode,country,city,isp,query")
                .header("User-Agent", "MahiruShiinaVPN/2.3")
                .post(bodyJson.toRequestBody(mediaType))
                .build()
            val batchClient = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()
            batchClient.newCall(req).execute().use { resp ->
                val remaining = resp.header("X-Rl")?.toIntOrNull()
                val ttl = resp.header("X-Ttl")?.toLongOrNull() ?: 60L
                if (remaining != null && remaining <= 1) {
                    ipApiCooldownUntilMs = System.currentTimeMillis() + (ttl + 2L) * 1000L
                }
                if (!resp.isSuccessful) {
                    if (resp.code == 429) {
                        ipApiCooldownUntilMs = System.currentTimeMillis() + 65_000L
                    }
                    return false
                }
                val raw = resp.body?.string() ?: return false
                val arr = gson.fromJson(raw, JsonArray::class.java) ?: return false
                for (el in arr) {
                    if (!el.isJsonObject) continue
                    val o = el.asJsonObject
                    if (o.get("status")?.asString != "success") continue
                    val q = o.get("query")?.asString ?: continue
                    val cc = o.get("countryCode")?.asString?.uppercase()?.take(2) ?: continue
                    val city = o.get("city")?.asString.orEmpty()
                    val isp = o.get("isp")?.asString.orEmpty()
                    val wc = WorldCountries.findByCode(cc)
                    memCache[q] = GeoInfo(q, cc, wc.nameEs, city, isp)
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun lookupFreeIpApi(ip: String): GeoInfo? {
        return try {
            val url = if (ip.isBlank()) "https://free.freeipapi.com/api/v1/json/" else "https://free.freeipapi.com/api/v1/json/$ip"
            val req = Request.Builder().url(url).header("User-Agent", "MahiruShiinaVPN/2.3").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val o = gson.fromJson(raw, JsonObject::class.java) ?: return null
                val cc = o.get("countryCode")?.asString?.uppercase()?.take(2) ?: return null
                val resolvedIp = o.get("ipAddress")?.asString ?: ip
                val country = o.get("countryName")?.asString ?: WorldCountries.findByCode(cc).nameEs
                val city = o.get("cityName")?.asString.orEmpty()
                val isp = o.get("asnOrganization")?.asString.orEmpty()
                val isProxy = runCatching { o.get("isProxy")?.asBoolean ?: false }.getOrDefault(false)
                GeoInfo(resolvedIp, cc, country, city, isp, "", isProxy)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun auditCurrentIp(): String {
        val fip = lookupFreeIpApi("")
        if (fip != null && fip.ip.isNotBlank()) {
            val wc = WorldCountries.findByCode(fip.countryCode)
            val proxyLabel = if (fip.isProxy) "Sí (Proxy/VPN detectado)" else "No (IP residencial/móvil)"
            return "IP Pública: ${fip.ip}\nPaís detectado: ${wc.flag} ${wc.nameEs} (${fip.countryCode})${if (fip.city.isNotBlank()) " — ${fip.city}" else ""}\nASN / ISP: ${fip.isp.ifBlank { "Desconocido" }}\nProxy/VPN activo: $proxyLabel\nFuente: FreeIPAPI (HTTPS)"
        }
        val sources = listOf("https://ipwho.is/", "http://ip-api.com/json/?fields=status,query,country,countryCode,city,isp,timezone")
        for (url in sources) {
            val raw = try {
                val req = Request.Builder().url(url).header("User-Agent", "MahiruShiinaVPN/2.3").build()
                client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
            } catch (_: Exception) { null }
            if (raw != null) {
                val parsed = runCatching {
                    val j = JSONObject(raw)
                    val ip = j.optString("ip").ifBlank { j.optString("query", "Desconocida") }
                    val cc = j.optString("country_code").ifBlank { j.optString("countryCode", "XX") }.uppercase().take(2)
                    val wc = WorldCountries.findByCode(cc)
                    val city = j.optString("city", "")
                    val isp = j.optJSONObject("connection")?.optString("isp") ?: j.optString("isp", "Desconocido")
                    val tz = j.optJSONObject("timezone")?.optString("id") ?: j.optString("timezone", "")
                    "IP Pública: $ip\nPaís detectado: ${wc.flag} ${wc.nameEs} ($cc)${if (city.isNotBlank()) " — $city" else ""}\nISP: $isp\nZona horaria IP: $tz"
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return "No se pudo consultar el auditor de IP ahora (revisa tu red)."
    }
}
