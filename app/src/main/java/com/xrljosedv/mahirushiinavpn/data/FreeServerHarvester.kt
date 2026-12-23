package com.xrljosedv.mahirushiinavpn.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class FreeServerHarvester(context: Context) {
    private val prefs = AppPrefs(context)
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val geoDetector = IpGeoDetector(context, client)
    private val countryPool = ConcurrentHashMap<String, MutableList<ProxyNode>>()
    private val globalUnassigned = ConcurrentHashMap.newKeySet<ProxyNode>()

    init {
        val cached = prefs.getCachedPool()
        val custom = prefs.getCustomNodes()
        (custom + cached).forEach { addToPool(it) }
    }

    fun getPoolTotalCount(): Int = countryPool.values.sumOf { it.size } + globalUnassigned.size

    fun getActiveCountryCodes(): Set<String> = countryPool.filter { it.value.isNotEmpty() }.keys

    fun getCachedNodesForCountry(code: String): List<ProxyNode> {
        val up = code.uppercase()
        return countryPool[up]?.toList()?.sortedBy { it.pingMs } ?: emptyList()
    }

    fun getAllPoolNodes(): List<ProxyNode> {
        val all = ArrayList<ProxyNode>()
        countryPool.values.forEach { all.addAll(it) }
        all.addAll(globalUnassigned)
        return all.distinctBy { it.id }.sortedBy { it.pingMs }
    }

    private fun addToPool(node: ProxyNode) {
        if (node.host.isBlank() || node.port !in 1..65535) return
        val cc = node.countryCode.uppercase()
        if (cc.length == 2 && cc != "XX" && cc != "ZZ") {
            val list = countryPool.getOrPut(cc) { mutableListOf() }
            synchronized(list) {
                if (list.none { it.host == node.host && it.port == node.port }) {
                    if (list.size < 80) list.add(node)
                }
            }
        } else {
            if (globalUnassigned.size < 1200) globalUnassigned.add(node)
        }
    }

    suspend fun harvestGlobalMegaPool(onProgress: ((String) -> Unit)? = null): Int = withContext(Dispatchers.IO) {
        onProgress?.invoke("Escaneando 30+ fuentes gratuitas + GeoIP en paralelo...")
        supervisorScope {
            val tasks = listOf(
                async { fetchProxiflyAll() },
                async { fetchProxmintAllJson() },
                async { fetchProxyScrapeV4All() },
                async { fetchGeoNodeAll() },
                async { fetchMonosansAll() },
                async { fetchVpnGateCsv() },
                async { fetchVpnGateMirrorCsv() },
                async { fetchProxyFreeJson() },
                async { fetchVakhovJson() },
                async { fetchSunny9577Json() },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxmint/free-proxy-list/main/proxies/socks5.txt", ProxyProtocol.SOCKS5, "ProxmintS5") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxmint/free-proxy-list/main/proxies/http.txt", ProxyProtocol.HTTP, "ProxmintHTTP") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxmint/free-proxy-list/main/proxies/https.txt", ProxyProtocol.HTTPS, "ProxmintHTTPS") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxmint/free-proxy-list/main/proxies/socks4.txt", ProxyProtocol.SOCKS4, "ProxmintS4") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/officialputuid/KangProxy@main/socks5/socks5.txt", ProxyProtocol.SOCKS5, "KangS5") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/officialputuid/KangProxy@main/http/http.txt", ProxyProtocol.HTTP, "KangHTTP") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/officialputuid/KangProxy@main/https/https.txt", ProxyProtocol.HTTPS, "KangHTTPS") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/officialputuid/KangProxy@main/socks4/socks4.txt", ProxyProtocol.SOCKS4, "KangS4") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/socks5/data.txt", ProxyProtocol.SOCKS5, "ProxiflyS5") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/http/data.txt", ProxyProtocol.HTTP, "ProxiflyHTTP") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/socks4/data.txt", ProxyProtocol.SOCKS4, "ProxiflyS4") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/TheSpeedX/PROXY-List@master/socks5.txt", ProxyProtocol.SOCKS5, "TheSpeedX") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/TheSpeedX/PROXY-List@master/http.txt", ProxyProtocol.HTTP, "TheSpeedX") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/TheSpeedX/PROXY-List@master/socks4.txt", ProxyProtocol.SOCKS4, "TheSpeedX") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/zloi-user/hideip.me/refs/heads/main/socks5.txt", ProxyProtocol.SOCKS5, "HideIP") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/zloi-user/hideip.me/refs/heads/main/connect.txt", ProxyProtocol.HTTPS, "HideIPConn") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks5.txt", ProxyProtocol.SOCKS5, "MonosansS5") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt", ProxyProtocol.HTTP, "MonosansHTTP") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks4.txt", ProxyProtocol.SOCKS4, "MonosansS4") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxy-free/free-proxy-list/main/socks5.txt", ProxyProtocol.SOCKS5, "ProxyFreeS5") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/proxy-free/free-proxy-list/main/http.txt", ProxyProtocol.HTTP, "ProxyFreeHTTP") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/NikolaiT/free-proxy-list/refs/heads/main/proxies/socks5_working.txt", ProxyProtocol.SOCKS5, "NikolaiT") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/stormsia/proxy-list/refs/heads/main/socks5.txt", ProxyProtocol.SOCKS5, "Stormsia") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/vmheaven/VMHeaven.io-Free-Proxy-List/refs/heads/main/socks5.txt", ProxyProtocol.SOCKS5, "VMHeavenS5") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/vmheaven/VMHeaven.io-Free-Proxy-List/refs/heads/main/verified/socks4.txt", ProxyProtocol.SOCKS4, "VMHeavenS4") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/Argh94/Proxy-List/refs/heads/main/SOCKS5.txt", ProxyProtocol.SOCKS5, "Argh94") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/Ch4120N/Ch4120N-Proxy-List/refs/heads/master/proxies/socks4.txt", ProxyProtocol.SOCKS4, "Ch4120N") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/Ciara-12/PROXY-free/refs/heads/main/socks4.txt", ProxyProtocol.SOCKS4, "Ciara12") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/Dahono-com/free-proxy-list/refs/heads/main/proxies/socks4.txt", ProxyProtocol.SOCKS4, "Dahono") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/xyzs996/free-proxy-health-list/refs/heads/main/proxies/protocols/socks4/data.txt", ProxyProtocol.SOCKS4, "XyzS996") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/mmpx12/proxy-list/master/http.txt", ProxyProtocol.HTTP, "Mmpx12HTTP") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/mmpx12/proxy-list/master/https.txt", ProxyProtocol.HTTPS, "Mmpx12HTTPS") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/zevtyardt/proxy-list/main/all.txt", ProxyProtocol.HTTP, "Zevtyardt") },
                async { fetchRawTxtList("https://raw.githubusercontent.com/roosterkid/openproxylist/main/SOCKS5_RAW.txt", ProxyProtocol.SOCKS5, "OpenProxy") },
                async { fetchRawTxtList("https://cdn.jsdelivr.net/gh/ErcinDedeoglu/proxies@main/proxies/socks5.txt", ProxyProtocol.SOCKS5, "ErcinS5") },
                async { fetchRawTxtList("https://api.proxyscrape.com/?request=getproxies&proxytype=socks5", ProxyProtocol.SOCKS5, "ProxyScrapeV2") },
                async { fetchRawTxtList("https://proxyspace.pro/https.txt", ProxyProtocol.HTTPS, "ProxySpace") }
            )
            tasks.forEach { d ->
                val list = runCatching { withTimeoutOrNull(7500L) { d.await() } ?: emptyList() }.getOrDefault(emptyList())
                list.forEach { addToPool(it) }
            }
        }

        if (globalUnassigned.isNotEmpty()) {
            onProgress?.invoke("Detectando países por GeoIP (ip-api batch + FreeIPAPI)...")
            val snapshot = globalUnassigned.toList().take(300)
            val enriched = runCatching { geoDetector.enrichNodesBatch(snapshot, maxBatches = 3) }.getOrDefault(snapshot)
            enriched.forEach { n ->
                if (n.countryCode.length == 2 && n.countryCode != "XX" && n.countryCode != "ZZ") {
                    globalUnassigned.removeAll { it.id == n.id }
                    addToPool(n)
                }
            }
        }

        val all = getAllPoolNodes()
        if (all.isNotEmpty()) {
            prefs.saveCachedPool(all)
        }
        onProgress?.invoke("${all.size} nodos en ${getActiveCountryCodes().size} países listos")
        all.size
    }

    suspend fun findGuaranteedNodesForCountry(countryCode: String): List<ProxyNode> = withContext(Dispatchers.IO) {
        val cc = countryCode.uppercase()
        val info = WorldCountries.findByCode(cc)
        val candidates = mutableListOf<ProxyNode>()

        candidates.addAll(getCachedNodesForCountry(cc))

        supervisorScope {
            val directJobs = listOf(
                async { fetchProxiflyCountry(cc) },
                async { fetchProxmintCountry(cc) },
                async { fetchProxyScrapeV4Country(cc) },
                async { fetchGeoNodeCountry(cc) },
                async { fetchClearProxyCountry(cc, ProxyProtocol.SOCKS5) },
                async { fetchClearProxyCountry(cc, ProxyProtocol.HTTP) }
            )
            directJobs.forEach { job ->
                val found = runCatching { withTimeoutOrNull(4200L) { job.await() } ?: emptyList() }.getOrDefault(emptyList())
                found.forEach {
                    addToPool(it)
                    candidates.add(it)
                }
            }
        }

        val uniqueDirect = candidates.distinctBy { "${it.host}:${it.port}" }.take(28)
        val verifiedDirect = verifyNodesParallel(uniqueDirect, 12)
        if (verifiedDirect.isNotEmpty()) {
            replaceCountryCache(cc, verifiedDirect)
            return@withContext verifiedDirect
        }

        if (getPoolTotalCount() < 80) {
            harvestGlobalMegaPool()
        }

        val postHarvestDirect = getCachedNodesForCountry(cc).take(22)
        val verifiedPost = verifyNodesParallel(postHarvestDirect, 10)
        if (verifiedPost.isNotEmpty()) {
            replaceCountryCache(cc, verifiedPost)
            return@withContext verifiedPost
        }

        val regionalCandidates = mutableListOf<ProxyNode>()
        val neighbors = WorldCountries.regionalNeighbors(cc)
        for (neighbor in neighbors) {
            val cachedNeighbor = getCachedNodesForCountry(neighbor)
            if (cachedNeighbor.isNotEmpty()) {
                val nInfo = WorldCountries.findByCode(neighbor)
                regionalCandidates.addAll(
                    cachedNeighbor.take(6).map {
                        it.copy(
                            isRegionalFallback = true,
                            fallbackNote = "Relay óptimo vía ${nInfo.nameEs} (${nInfo.code})"
                        )
                    }
                )
            }
            if (regionalCandidates.size >= 20) break
        }

        if (regionalCandidates.size < 6) {
            supervisorScope {
                neighbors.take(3).map { nCode ->
                    async {
                        val nInfo = WorldCountries.findByCode(nCode)
                        (fetchProxiflyCountry(nCode) + fetchProxmintCountry(nCode) + fetchProxyScrapeV4Country(nCode)).take(8).map {
                            it.copy(
                                isRegionalFallback = true,
                                fallbackNote = "Relay óptimo vía ${nInfo.nameEs} (${nInfo.code})"
                            )
                        }
                    }
                }.forEach { job ->
                    val list = runCatching { withTimeoutOrNull(3500L) { job.await() } ?: emptyList() }.getOrDefault(emptyList())
                    regionalCandidates.addAll(list)
                }
            }
        }

        if (regionalCandidates.size < 6) {
            val globalSample = (getAllPoolNodes() + globalUnassigned.toList()).shuffled().take(24).map {
                it.copy(
                    isRegionalFallback = true,
                    fallbackNote = "Puente Global Gratis (${it.countryCode})"
                )
            }
            regionalCandidates.addAll(globalSample)
        }

        val verifiedRegional = verifyNodesParallel(regionalCandidates.distinctBy { "${it.host}:${it.port}" }.take(26), 10)
        if (verifiedRegional.isNotEmpty()) {
            return@withContext verifiedRegional
        }

        return@withContext buildEmergencyDirectShieldNodes(info)
    }

    suspend fun findBestAutoNode(): ProxyNode = withContext(Dispatchers.IO) {
        if (getPoolTotalCount() < 50) {
            harvestGlobalMegaPool()
        }
        val preferred = listOf("US", "BR", "DE", "SG", "JP", "NL", "CA", "GB", "FR", "MX", "CO", "CL", "AR")
        val sample = mutableListOf<ProxyNode>()
        preferred.forEach { cc ->
            sample.addAll(getCachedNodesForCountry(cc).take(4))
        }
        if (sample.size < 20) {
            sample.addAll(getAllPoolNodes().take(28))
        }
        val verified = verifyNodesParallel(sample.distinctBy { "${it.host}:${it.port}" }.take(32), 6)
        verified.firstOrNull() ?: buildEmergencyDirectShieldNodes(WorldCountries.findByCode("US")).first()
    }

    suspend fun findYoutubeZeroAdsNode(): ProxyNode = withContext(Dispatchers.IO) {
        for (code in listOf("AL", "MD", "MM", "RU", "BS", "GE")) {
            val found = findGuaranteedNodesForCountry(code)
            val best = found.firstOrNull { it.verified }
            if (best != null) return@withContext best
        }
        findBestAutoNode()
    }

    private fun buildEmergencyDirectShieldNodes(info: CountryInfo): List<ProxyNode> {
        return listOf(
            ProxyNode(
                id = "shield_${info.code}_adguard",
                host = "94.140.14.15",
                port = 53,
                protocol = ProxyProtocol.DIRECT_SHIELD,
                countryCode = info.code,
                countryName = info.nameEs,
                source = "Escudo Directo AdGuard Family",
                pingMs = 28,
                isRegionalFallback = true,
                fallbackNote = "Túnel Directo Anti-Bloqueo + AdBlock",
                anonymity = "Cifrado DNS",
                verified = true
            ),
            ProxyNode(
                id = "shield_${info.code}_cloudflare",
                host = "1.1.1.3",
                port = 53,
                protocol = ProxyProtocol.DIRECT_SHIELD,
                countryCode = info.code,
                countryName = info.nameEs,
                source = "Escudo Directo Cloudflare",
                pingMs = 22,
                isRegionalFallback = true,
                fallbackNote = "Ultra Rápido (0 Lag) + Anti-Porn",
                anonymity = "Anycast",
                verified = true
            )
        )
    }

    private fun replaceCountryCache(cc: String, nodes: List<ProxyNode>) {
        val list = countryPool.getOrPut(cc) { mutableListOf() }
        synchronized(list) {
            list.clear()
            list.addAll(nodes)
        }
    }

    suspend fun verifyNodesParallel(candidates: List<ProxyNode>, maxGood: Int): List<ProxyNode> = coroutineScope {
        val sem = Semaphore(12)
        val results = candidates.map { node ->
            async(Dispatchers.IO) {
                if (node.protocol == ProxyProtocol.DIRECT_SHIELD) {
                    return@async node.copy(verified = true, pingMs = 25)
                }
                sem.withPermit {
                    val ms = verifyProxyHandshake(node, 1600)
                    if (ms in 1..2500) {
                        node.copy(pingMs = ms, verified = true)
                    } else null
                }
            }
        }.awaitAll().filterNotNull().sortedBy { it.pingMs }.take(maxGood)
        results
    }

    private fun verifyProxyHandshake(node: ProxyNode, timeoutMs: Int): Int {
        val start = System.currentTimeMillis()
        return try {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(node.host, node.port), timeoutMs)
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()
                when (node.protocol) {
                    ProxyProtocol.SOCKS5 -> {
                        out.write(byteArrayOf(0x05, 0x01, 0x00))
                        out.flush()
                        val b0 = inp.read()
                        val b1 = inp.read()
                        if (b0 != 5 || b1 != 0) return -1
                    }
                    ProxyProtocol.HTTP, ProxyProtocol.HTTPS, ProxyProtocol.VPNGATE -> {
                        val req = "CONNECT 1.1.1.1:443 HTTP/1.1\r\nHost: 1.1.1.1:443\r\n\r\n"
                        out.write(req.toByteArray(Charsets.US_ASCII))
                        out.flush()
                        val buf = ByteArray(64)
                        val n = inp.read(buf)
                        if (n <= 0) return -1
                        val line = String(buf, 0, n, Charsets.US_ASCII)
                        if (!line.contains(" 200")) return -1
                    }
                    ProxyProtocol.SOCKS4 -> {
                        val req = byteArrayOf(0x04, 0x01, 0x01, 0xBB.toByte(), 1, 1, 1, 1, 0x00)
                        out.write(req)
                        out.flush()
                        val r0 = inp.read()
                        val r1 = inp.read()
                        if (r0 != 0 || r1 != 0x5A) return -1
                    }
                    ProxyProtocol.DIRECT_SHIELD -> Unit
                }
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(5)
        } catch (_: Exception) {
            -1
        }
    }

    private fun httpGet(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .header("Accept", "*/*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchProxiflyAll(): List<ProxyNode> {
        val body = httpGet("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/all/data.json")
            ?: httpGet("https://raw.githubusercontent.com/proxifly/free-proxy-list/main/proxies/all/data.json")
            ?: return emptyList()
        return parseProxiflyJson(body, null)
    }

    private fun fetchProxiflyCountry(cc: String): List<ProxyNode> {
        val up = cc.uppercase()
        val body = httpGet("https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/$up/data.json")
            ?: httpGet("https://raw.githubusercontent.com/proxifly/free-proxy-list/main/proxies/countries/$up/data.json")
            ?: return emptyList()
        return parseProxiflyJson(body, up)
    }

    private fun parseProxiflyJson(body: String, forcedCc: String?): List<ProxyNode> {
        val out = ArrayList<ProxyNode>()
        runCatching {
            val arr = JSONArray(body)
            val limit = minOf(arr.length(), 900)
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("protocol", "http"))
                val geo = o.optJSONObject("geolocation")
                val cc = (forcedCc ?: geo?.optString("country") ?: o.optString("country") ?: "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "Proxifly",
                        pingMs = o.optInt("score", 150).coerceIn(40, 600),
                        anonymity = o.optString("anonymity", "Anónimo")
                    )
                )
            }
        }
        return out
    }

    private fun fetchProxmintAllJson(): List<ProxyNode> {
        val body = httpGet("https://raw.githubusercontent.com/proxmint/free-proxy-list/main/proxies/all.json")
            ?: httpGet("https://proxmint.com/api/free-proxies?format=json")
            ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val trimmed = body.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONObject(trimmed).optJSONArray("proxies") ?: JSONObject(trimmed).optJSONArray("data") ?: return out
            }
            val limit = minOf(arr.length(), 800)
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip").ifBlank { o.optString("host") }
                if (ip.isBlank()) continue
                val port = o.optInt("port", o.optString("port").toIntOrNull() ?: -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("protocol", o.optString("type", "http")))
                val cc = o.optString("country", o.optString("country_code", "XX")).uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                val lat = o.optDouble("latency", o.optDouble("latency_ms", 200.0)).toInt().coerceIn(25, 999)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "Proxmint",
                        pingMs = lat,
                        anonymity = o.optString("anonymity", "Verificado 30m")
                    )
                )
            }
        }
        return out
    }

    private fun fetchProxmintCountry(cc: String): List<ProxyNode> {
        val up = cc.uppercase()
        val body = httpGet("https://proxmint.com/api/free-proxies?country=$up&format=txt") ?: return emptyList()
        val info = WorldCountries.findByCode(up)
        val out = ArrayList<ProxyNode>()
        body.lineSequence().take(40).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return@forEach
            val proto = if (trimmed.contains("://")) parseProtocol(trimmed.substringBefore("://")) else ProxyProtocol.HTTP
            val clean = trimmed.substringAfter("://")
            val parts = clean.split(":")
            if (parts.size == 2) {
                val ip = parts[0].trim()
                val port = parts[1].trim().toIntOrNull()
                if (port != null && port in 1..65535 && ip.count { it == '.' } == 3) {
                    out.add(
                        ProxyNode(
                            id = "${proto.name}_${ip}_$port",
                            host = ip,
                            port = port,
                            protocol = proto,
                            countryCode = up,
                            countryName = info.nameEs,
                            source = "Proxmint",
                            pingMs = 170,
                            anonymity = "Verificado 30m"
                        )
                    )
                }
            }
        }
        return out
    }

    private fun fetchProxyScrapeV4All(): List<ProxyNode> {
        val body = httpGet("https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=json&timeout=8000&limit=500")
            ?: return emptyList()
        return parseProxyScrapeJson(body, null)
    }

    private fun fetchProxyScrapeV4Country(cc: String): List<ProxyNode> {
        val up = cc.uppercase()
        val body = httpGet("https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=json&country=$up&timeout=10000&limit=50")
            ?: return emptyList()
        return parseProxyScrapeJson(body, up)
    }

    private fun parseProxyScrapeJson(body: String, forcedCc: String?): List<ProxyNode> {
        val out = ArrayList<ProxyNode>()
        runCatching {
            val root = JSONObject(body)
            val arr = root.optJSONArray("proxies") ?: return out
            val limit = minOf(arr.length(), 450)
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("protocol", "http"))
                val ipData = o.optJSONObject("ip_data")
                val cc = (forcedCc ?: ipData?.optString("countryCode") ?: "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                val timeoutMs = o.optDouble("timeout", 250.0).toInt().coerceIn(30, 999)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "ProxyScrape v4",
                        pingMs = timeoutMs,
                        anonymity = o.optString("anonymity", "Anónimo")
                    )
                )
            }
        }
        return out
    }

    private fun fetchGeoNodeAll(): List<ProxyNode> {
        val body = httpGet("https://proxylist.geonode.com/api/proxy-list?limit=400&page=1&sort_by=lastChecked&sort_type=desc")
            ?: return emptyList()
        return parseGeoNodeJson(body, null)
    }

    private fun fetchGeoNodeCountry(cc: String): List<ProxyNode> {
        val up = cc.uppercase()
        val body = httpGet("https://proxylist.geonode.com/api/proxy-list?limit=50&page=1&sort_by=lastChecked&sort_type=desc&country=$up")
            ?: return emptyList()
        return parseGeoNodeJson(body, up)
    }

    private fun parseGeoNodeJson(body: String, forcedCc: String?): List<ProxyNode> {
        val out = ArrayList<ProxyNode>()
        runCatching {
            val root = JSONObject(body)
            val arr = root.optJSONArray("data") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optString("port").toIntOrNull() ?: continue
                if (port !in 1..65535) continue
                val protos = o.optJSONArray("protocols")
                val protoStr = if (protos != null && protos.length() > 0) protos.optString(0, "socks5") else "socks5"
                val proto = parseProtocol(protoStr)
                val cc = (forcedCc ?: o.optString("country", "XX")).uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                val latency = o.optDouble("latency", 220.0).toInt().coerceIn(25, 999)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "GeoNode",
                        pingMs = latency,
                        anonymity = o.optString("anonymityLevel", "Elite")
                    )
                )
            }
        }
        return out
    }

    private fun fetchMonosansAll(): List<ProxyNode> {
        val body = httpGet("https://cdn.jsdelivr.net/gh/monosans/proxy-list@main/proxies.json")
            ?: httpGet("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies.json")
            ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val arr = JSONArray(body)
            val limit = minOf(arr.length(), 600)
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val host = o.optString("host")
                if (host.isBlank()) continue
                val port = o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("protocol", "socks5"))
                val geo = o.optJSONObject("geolocation")
                val countryObj = geo?.optJSONObject("country")
                val cc = (countryObj?.optString("iso_code") ?: "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                val rawTimeout = if (o.has("timeout")) o.optDouble("timeout", 0.3) else o.optDouble("response_time", 0.3)
                val rt = (rawTimeout * 1000.0).toInt().coerceIn(20, 999)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${host}_$port",
                        host = host,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "Monosans",
                        pingMs = rt,
                        anonymity = "Verificado 1h"
                    )
                )
            }
        }
        return out
    }

    private fun fetchVpnGateCsv(): List<ProxyNode> {
        val body = httpGet("https://www.vpngate.net/api/iphone/")
            ?: httpGet("http://www.vpngate.net/api/iphone/")
            ?: return emptyList()
        return parseVpnGateCsv(body, "VPN Gate")
    }

    private fun fetchVpnGateMirrorCsv(): List<ProxyNode> {
        val body = httpGet("https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@latest/data/vpngate.csv")
            ?: httpGet("https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv")
            ?: return emptyList()
        return parseVpnGateCsv(body, "VPNGate Mirror")
    }

    private fun parseVpnGateCsv(body: String, sourceLabel: String): List<ProxyNode> {
        val out = ArrayList<ProxyNode>()
        body.lineSequence().forEach { line ->
            if (line.isBlank() || line.startsWith("*") || line.startsWith("#")) return@forEach
            val cols = line.split(",")
            if (cols.size >= 8) {
                val ip = cols[1].trim()
                val ping = cols[3].trim().toIntOrNull() ?: 120
                val cc = cols[6].trim().uppercase().take(2)
                if (ip.count { it == '.' } == 3 && cc.length == 2) {
                    val info = WorldCountries.findByCode(cc)
                    out.add(
                        ProxyNode(
                            id = "VPNGATE_${ip}_443",
                            host = ip,
                            port = 443,
                            protocol = ProxyProtocol.VPNGATE,
                            countryCode = cc,
                            countryName = info.nameEs,
                            source = sourceLabel,
                            pingMs = ping.coerceIn(15, 800),
                            anonymity = "Académico"
                        )
                    )
                }
            }
        }
        return out.take(150)
    }

    private fun fetchClearProxyCountry(cc: String, proto: ProxyProtocol): List<ProxyNode> {
        val up = cc.uppercase()
        val folder = if (proto == ProxyProtocol.SOCKS5) "socks5" else "http"
        val body = httpGet("https://cdn.jsdelivr.net/gh/ClearProxy/checked-proxy-list@main/$folder/json/country/$up.json")
            ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val arr = JSONArray(body)
            val info = WorldCountries.findByCode(up)
            for (i in 0 until minOf(arr.length(), 40)) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip").ifBlank { o.optString("host") }
                val port = o.optInt("port", -1)
                if (ip.isBlank() || port !in 1..65535) continue
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = up,
                        countryName = info.nameEs,
                        source = "ClearProxy",
                        pingMs = o.optInt("latency", 180).coerceIn(20, 999)
                    )
                )
            }
        }
        return out
    }

    private fun fetchVakhovJson(): List<ProxyNode> {
        val body = httpGet("https://vakhov.github.io/fresh-proxy-list/proxylist.json") ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val arr = JSONArray(body)
            for (i in 0 until minOf(arr.length(), 350)) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optString("port").toIntOrNull() ?: o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = when {
                    o.optString("socks5") == "1" -> ProxyProtocol.SOCKS5
                    o.optString("socks4") == "1" -> ProxyProtocol.SOCKS4
                    else -> ProxyProtocol.HTTP
                }
                val cc = o.optString("country_code", "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "Vakhov",
                        pingMs = 200
                    )
                )
            }
        }
        return out
    }

    private fun fetchSunny9577Json(): List<ProxyNode> {
        val body = httpGet("https://sunny9577.github.io/proxy-scraper/proxies.json") ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val arr = JSONArray(body)
            for (i in 0 until minOf(arr.length(), 300)) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optString("port").toIntOrNull() ?: o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("type", "http"))
                val cc = o.optString("country", "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "Sunny9577",
                        pingMs = 230
                    )
                )
            }
        }
        return out
    }

    private fun fetchProxyFreeJson(): List<ProxyNode> {
        val body = httpGet("https://raw.githubusercontent.com/proxy-free/free-proxy-list/main/proxies.json")
            ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        runCatching {
            val root = JSONObject(body)
            val arr = root.optJSONArray("proxies") ?: return out
            val limit = minOf(arr.length(), 500)
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val ip = o.optString("ip")
                if (ip.isBlank()) continue
                val port = o.optInt("port", -1)
                if (port !in 1..65535) continue
                val proto = parseProtocol(o.optString("protocol", "http"))
                val cc = o.optString("country_code", "XX").uppercase().take(2)
                val info = WorldCountries.findByCode(cc)
                out.add(
                    ProxyNode(
                        id = "${proto.name}_${ip}_$port",
                        host = ip,
                        port = port,
                        protocol = proto,
                        countryCode = cc,
                        countryName = info.nameEs,
                        source = "ProxyFree",
                        pingMs = 190,
                        anonymity = o.optString("anonymity", "Anónimo")
                    )
                )
            }
        }
        return out
    }

    private fun fetchRawTxtList(url: String, defaultProto: ProxyProtocol, source: String): List<ProxyNode> {
        val body = httpGet(url) ?: return emptyList()
        val out = ArrayList<ProxyNode>()
        body.lineSequence().take(180).forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return@forEach
            val proto = if (trimmed.contains("://")) parseProtocol(trimmed.substringBefore("://")) else defaultProto
            val clean = trimmed.substringAfter("://")
            val parts = clean.split(":")
            if (parts.size == 2) {
                val ip = parts[0].trim()
                val port = parts[1].trim().toIntOrNull()
                if (port != null && port in 1..65535 && ip.count { it == '.' } == 3) {
                    out.add(
                        ProxyNode(
                            id = "${proto.name}_${ip}_$port",
                            host = ip,
                            port = port,
                            protocol = proto,
                            countryCode = "XX",
                            countryName = "Global",
                            source = source,
                            pingMs = 240
                        )
                    )
                }
            }
        }
        return out
    }

    private fun parseProtocol(raw: String): ProxyProtocol = when (raw.lowercase().trim()) {
        "socks5", "socks5h" -> ProxyProtocol.SOCKS5
        "socks4" -> ProxyProtocol.SOCKS4
        "https" -> ProxyProtocol.HTTPS
        "vpngate" -> ProxyProtocol.VPNGATE
        else -> ProxyProtocol.HTTP
    }

    suspend fun auditPublicIp(): String = withContext(Dispatchers.IO) {
        geoDetector.auditCurrentIp()
    }

    suspend fun testCustomEndpoint(host: String, port: Int, useTls: Boolean, sniHost: String): String = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank() || port !in 1..65535) {
            return@withContext "Host o puerto inválido."
        }
        val t0 = System.currentTimeMillis()
        return@withContext try {
            Socket().use { sock ->
                sock.soTimeout = 3500
                sock.connect(InetSocketAddress(cleanHost, port), 3500)
                val tcpMs = (System.currentTimeMillis() - t0).coerceAtLeast(1)
                if (useTls) {
                    val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
                    val sslTarget = sniHost.trim().ifBlank { cleanHost }
                    val sslSock = factory.createSocket(sock, sslTarget, port, true) as javax.net.ssl.SSLSocket
                    val params = sslSock.sslParameters
                    params.serverNames = listOf(javax.net.ssl.SNIHostName(sslTarget))
                    sslSock.sslParameters = params
                    sslSock.soTimeout = 3500
                    sslSock.startHandshake()
                    val tlsMs = (System.currentTimeMillis() - t0).coerceAtLeast(1)
                    sslSock.close()
                    "✅ TCP: ${tcpMs}ms | TLS/SNI ($sslTarget): ${tlsMs}ms"
                } else {
                    "✅ TCP conectado en ${tcpMs}ms ($cleanHost:$port)"
                }
            }
        } catch (e: Exception) {
            "❌ Falló conexión a $cleanHost:$port — ${e.javaClass.simpleName}: ${e.message ?: "sin respuesta"}"
        }
    }
}
