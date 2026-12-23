package com.xrljosedv.mahirushiinavpn

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.content.res.ColorStateList
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.xrljosedv.mahirushiinavpn.data.AppPrefs
import com.xrljosedv.mahirushiinavpn.data.BlocklistEngine
import com.xrljosedv.mahirushiinavpn.data.CountryInfo
import com.xrljosedv.mahirushiinavpn.data.CustomTunnelConfig
import com.xrljosedv.mahirushiinavpn.data.DnsProvider
import com.xrljosedv.mahirushiinavpn.data.FreeServerHarvester
import com.xrljosedv.mahirushiinavpn.data.LiveTelemetry
import com.xrljosedv.mahirushiinavpn.data.NetDirection
import com.xrljosedv.mahirushiinavpn.data.NetManipulatorState
import com.xrljosedv.mahirushiinavpn.data.OperatorPresets
import com.xrljosedv.mahirushiinavpn.data.ProxyNode
import com.xrljosedv.mahirushiinavpn.data.ProxyProtocol
import com.xrljosedv.mahirushiinavpn.data.VpnMode
import com.xrljosedv.mahirushiinavpn.data.WorldCountries
import com.xrljosedv.mahirushiinavpn.overlay.FloatingNetControllerService
import com.xrljosedv.mahirushiinavpn.ui.CountryAdapter
import com.xrljosedv.mahirushiinavpn.ui.CountryUiRow
import com.xrljosedv.mahirushiinavpn.vpn.MahiruVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: AppPrefs
    private lateinit var harvester: FreeServerHarvester
    private lateinit var countryAdapter: CountryAdapter

    private var currentTab = 0
    private var countryCategory = 0
    private var sortActiveFirst = true
    private var searchQuery = ""
    private val expandedCountries = mutableSetOf<String>()
    private val loadingCountries = mutableSetOf<String>()
    private val verifiedCountryNodes = ConcurrentHashMap<String, List<ProxyNode>>()
    private var timerJob: Job? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            startVpnServiceNow()
        } else {
            Toast.makeText(this, "Debes aceptar el permiso VPN para activar el escudo", Toast.LENGTH_SHORT).show()
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = AppPrefs(this)
        NetManipulatorState.syncFromPrefs(prefs)
        harvester = FreeServerHarvester(this)

        requestNotificationPermissionIfNeeded()
        setupBottomNav()
        setupHomeTab()
        setupCountriesTab()
        setupTunnelTab()
        setupAdblockTab()
        setupSecurityTab()
        observeTelemetry()
        startSessionClock()

        refreshSelectedServerCard()
        renderCountriesList()

        lifecycleScope.launch {
            harvester.harvestGlobalMegaPool { status ->
                runOnUiThread {
                    findViewById<TextView>(R.id.tvHarvesterBanner).text = status
                    findViewById<TextView>(R.id.tvPoolSummary).text = status
                    renderCountriesList()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setupBottomNav() {
        val navItems = listOf(
            R.id.navHome,
            R.id.navCountries,
            R.id.navTunnel,
            R.id.navAdblock,
            R.id.navSecurity
        )
        navItems.forEachIndexed { idx, containerId ->
            findViewById<LinearLayout>(containerId).setOnClickListener { switchTab(idx) }
        }
        switchTab(0)
    }

    private fun switchTab(index: Int) {
        currentTab = index
        val views = listOf(
            findViewById<View>(R.id.tabHome),
            findViewById<View>(R.id.tabCountries),
            findViewById<View>(R.id.tabTunnel),
            findViewById<View>(R.id.tabAdblock),
            findViewById<View>(R.id.tabSecurity)
        )
        views.forEachIndexed { i, v -> v.visibility = if (i == index) View.VISIBLE else View.GONE }

        val icons = listOf(R.id.navHomeIcon, R.id.navCountriesIcon, R.id.navTunnelIcon, R.id.navAdblockIcon, R.id.navSecurityIcon)
        val texts = listOf(R.id.navHomeText, R.id.navCountriesText, R.id.navTunnelText, R.id.navAdblockText, R.id.navSecurityText)
        icons.forEachIndexed { i, iconId ->
            val tvIcon = findViewById<TextView>(iconId)
            val tvText = findViewById<TextView>(texts[i])
            if (i == index) {
                tvIcon.setBackgroundResource(R.drawable.bg_pill_gold)
                tvText.setTextColor(getColor(R.color.gold_accent))
            } else {
                tvIcon.background = null
                tvText.setTextColor(getColor(R.color.text_secondary))
            }
        }
        if (index == 2) loadTunnelConfigIntoUi(prefs.customTunnelConfig)
        if (index == 3) updateAdblockLogUi()
        if (index == 4) updateTargetAppsLabel()
    }

    private fun renderModeToggle() {
        val btnModeProxy = findViewById<TextView>(R.id.btnModeProxyVpn)
        val btnModeDirect = findViewById<TextView>(R.id.btnModeDirectWifi)
        val isDirect = prefs.vpnMode == VpnMode.DIRECT_WIFI
        if (isDirect) {
            btnModeDirect.setBackgroundResource(R.drawable.bg_pill_gold)
            btnModeDirect.setTextColor(getColor(R.color.text_dark))
            btnModeProxy.background = null
            btnModeProxy.setTextColor(getColor(R.color.text_secondary))
        } else {
            btnModeProxy.setBackgroundResource(R.drawable.bg_pill_gold)
            btnModeProxy.setTextColor(getColor(R.color.text_dark))
            btnModeDirect.background = null
            btnModeDirect.setTextColor(getColor(R.color.text_secondary))
        }
        refreshSelectedServerCard()
    }

    private fun setupHomeTab() {
        val btnModeProxy = findViewById<TextView>(R.id.btnModeProxyVpn)
        val btnModeDirect = findViewById<TextView>(R.id.btnModeDirectWifi)

        renderModeToggle()

        btnModeProxy.setOnClickListener {
            prefs.vpnMode = VpnMode.PROXY_VPN
            renderModeToggle()
            if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
        }
        btnModeDirect.setOnClickListener {
            prefs.vpnMode = VpnMode.DIRECT_WIFI
            renderModeToggle()
            if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
        }

        findViewById<FrameLayout>(R.id.btnConnectOrb).setOnClickListener {
            if (MahiruVpnService.isRunning) {
                stopVpnService()
            } else {
                startVpnWithPermissionCheck()
            }
        }

        findViewById<LinearLayout>(R.id.cardSelectedServer).setOnClickListener {
            switchTab(1)
        }

        findViewById<TextView>(R.id.btnFastBestNode).setOnClickListener {
            Toast.makeText(this, "Buscando el nodo gratuito más rápido...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                val best = harvester.findBestAutoNode()
                prefs.vpnMode = VpnMode.PROXY_VPN
                prefs.saveSelectedNode(best)
                renderModeToggle()
                Toast.makeText(this@MainActivity, "Nodo listo: ${best.countryName} (${best.pingMs}ms)", Toast.LENGTH_SHORT).show()
                startVpnWithPermissionCheck()
            }
        }

        findViewById<TextView>(R.id.btnQuickFloatToggle).setOnClickListener { toggleFloatingController() }
        findViewById<TextView>(R.id.btnLaunchFloatingGame).setOnClickListener {
            if (!MahiruVpnService.isRunning) {
                prefs.vpnMode = VpnMode.DIRECT_WIFI
                renderModeToggle()
                startVpnWithPermissionCheck()
            }
            toggleFloatingController(forceShow = true)
        }
        findViewById<TextView>(R.id.btnGameAnti999Quick).setOnClickListener {
            prefs.vpnMode = VpnMode.DIRECT_WIFI
            prefs.gameLowLatency = true
            prefs.directGameBypass = false
            prefs.dnsProvider = DnsProvider.CLOUDFLARE_FAST
            val curTun = prefs.customTunnelConfig
            if (curTun.enabled) {
                prefs.customTunnelConfig = curTun.copy(enabled = false)
            }
            NetManipulatorState.setPlay(resetHeld = true)
            renderModeToggle()
            Toast.makeText(this, "Modo Gaming Anti-999 activado (Directo + 1.1.1.1)", Toast.LENGTH_SHORT).show()
            startVpnWithPermissionCheck()
            toggleFloatingController(forceShow = true)
        }
        findViewById<TextView>(R.id.btnTargetAppPickerHome).setOnClickListener { openSplitAppPickerDialog() }
        findViewById<TextView>(R.id.btnConfigFloatButtons).setOnClickListener { openFloatButtonsConfigDialog() }
        findViewById<TextView>(R.id.btnCloseFloatButtons).setOnClickListener {
            val intent = Intent(this, FloatingNetControllerService::class.java).apply {
                action = FloatingNetControllerService.ACTION_HIDE
            }
            startService(intent)
            Toast.makeText(this, "Botones flotantes cerrados", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnCheckIp).setOnClickListener {
            val tvIp = findViewById<TextView>(R.id.tvPublicIpInfo)
            tvIp.text = "Consultando IP pública y comprobando fugas..."
            lifecycleScope.launch {
                val report = harvester.auditPublicIp()
                tvIp.text = report
            }
        }
    }

    private fun setupCountriesTab() {
        val rv = findViewById<RecyclerView>(R.id.rvCountries)
        rv.layoutManager = LinearLayoutManager(this)
        countryAdapter = CountryAdapter(
            onToggleCountry = { country -> handleCountryToggle(country) },
            onSelectNode = { node ->
                prefs.vpnMode = VpnMode.PROXY_VPN
                val tun = prefs.customTunnelConfig
                if (tun.enabled) {
                    prefs.customTunnelConfig = tun.copy(enabled = false)
                }
                prefs.saveSelectedNode(node)
                renderModeToggle()
                Toast.makeText(this, "Conectando a ${node.countryName} (${node.pingMs}ms)...", Toast.LENGTH_SHORT).show()
                switchTab(0)
                startVpnWithPermissionCheck()
            }
        )
        rv.adapter = countryAdapter

        val etSearch = findViewById<EditText>(R.id.etSearchCountry)
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderCountriesList()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val tabFree = findViewById<TextView>(R.id.tabCatFree)
        val tabStream = findViewById<TextView>(R.id.tabCatStreaming)
        val tabRecent = findViewById<TextView>(R.id.tabCatRecent)

        fun selectCat(cat: Int) {
            countryCategory = cat
            listOf(tabFree to 0, tabStream to 1, tabRecent to 2).forEach { (tv, c) ->
                if (c == cat) {
                    tv.setBackgroundResource(R.drawable.bg_pill_gold)
                    tv.setTextColor(getColor(R.color.text_dark))
                } else {
                    tv.background = null
                    tv.setTextColor(getColor(R.color.text_secondary))
                }
            }
            renderCountriesList()
        }

        tabFree.setOnClickListener { selectCat(0) }
        tabStream.setOnClickListener { selectCat(1) }
        tabRecent.setOnClickListener { selectCat(2) }

        val btnActiveOnly = findViewById<TextView>(R.id.btnToggleActiveOnly)
        btnActiveOnly.setOnClickListener {
            sortActiveFirst = !sortActiveFirst
            btnActiveOnly.text = if (sortActiveFirst) "Activos arriba ✓" else "Orden A-Z"
            renderCountriesList()
        }

        val swipe = findViewById<SwipeRefreshLayout>(R.id.swipeCountries)
        val runGlobalRefresh = {
            swipe.isRefreshing = true
            lifecycleScope.launch {
                val count = harvester.harvestGlobalMegaPool { msg ->
                    runOnUiThread {
                        findViewById<TextView>(R.id.tvPoolSummary).text = msg
                        findViewById<TextView>(R.id.tvHarvesterBanner).text = msg
                    }
                }
                swipe.isRefreshing = false
                renderCountriesList()
                Toast.makeText(this@MainActivity, "$count nodos gratuitos actualizados", Toast.LENGTH_SHORT).show()
            }
        }
        swipe.setOnRefreshListener { runGlobalRefresh() }
        findViewById<TextView>(R.id.btnRefreshServers).setOnClickListener { runGlobalRefresh() }
        findViewById<TextView>(R.id.btnAddCustomProxy).setOnClickListener { showAddCustomProxyDialog() }

        findViewById<TextView>(R.id.btnConnectZeroAds).setOnClickListener {
            Toast.makeText(this, "Buscando servidor YouTube 0-Ads (Albania/Moldavia/Myanmar)...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                val node = harvester.findYoutubeZeroAdsNode()
                prefs.vpnMode = VpnMode.PROXY_VPN
                prefs.saveSelectedNode(node)
                renderModeToggle()
                switchTab(0)
                startVpnWithPermissionCheck()
            }
        }
    }

    private fun setupTunnelTab() {
        val swEnabled = findViewById<Switch>(R.id.swTunnelEnabled)
        val etHost = findViewById<EditText>(R.id.etTunnelHost)
        val etPort = findViewById<EditText>(R.id.etTunnelPort)
        val etSni = findViewById<EditText>(R.id.etTunnelSni)
        val rgProto = findViewById<RadioGroup>(R.id.rgTunnelProtocol)
        val swTls = findViewById<Switch>(R.id.swTunnelTlsSni)
        val swWs = findViewById<Switch>(R.id.swTunnelWs)
        val etMtu = findViewById<EditText>(R.id.etTunnelMtu)
        val etDoh = findViewById<EditText>(R.id.etTunnelDoh)
        val etPayload = findViewById<EditText>(R.id.etTunnelPayload)
        val tvTest = findViewById<TextView>(R.id.tvTunnelTestResult)

        loadTunnelConfigIntoUi(prefs.customTunnelConfig)

        findViewById<TextView>(R.id.btnPickOperatorPreset).setOnClickListener {
            val presets = OperatorPresets.all
            val labels = presets.map { "${it.countryLabel} — ${it.operatorName}\n${it.modeLabel}" }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Plantillas por País / Operador")
                .setItems(labels) { _, idx ->
                    val tpl = presets[idx]
                    val cfg = OperatorPresets.toTunnelConfig(tpl)
                    if (tpl.defaultProtocol == ProxyProtocol.DIRECT_SHIELD) {
                        prefs.vpnMode = VpnMode.DIRECT_WIFI
                        prefs.dnsProvider = DnsProvider.CLOUDFLARE_FAST
                        prefs.customTunnelConfig = cfg
                        renderModeToggle()
                        Toast.makeText(this, "Plantilla Gaming Directo aplicada", Toast.LENGTH_SHORT).show()
                    } else {
                        prefs.customTunnelConfig = cfg
                        loadTunnelConfigIntoUi(cfg)
                        tvTest.text = tpl.note
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }

        findViewById<TextView>(R.id.btnTokenConnect).setOnClickListener {
            etPayload.setText("CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]")
        }
        findViewById<TextView>(R.id.btnTokenWs).setOnClickListener {
            etPayload.setText("GET / HTTP/1.1[crlf]Host: [host][crlf]User-Agent: [ua][crlf]Connection: Upgrade[crlf]Upgrade: websocket[crlf][crlf]")
            swWs.isChecked = true
        }
        findViewById<TextView>(R.id.btnTokenSplit).setOnClickListener {
            etPayload.setText("CONNECT [host_port] HTTP/1.1[crlf]Host: [host][crlf]X-Online-Host: [host][crlf]Proxy-Connection: Keep-Alive[crlf][crlf]")
        }
        findViewById<TextView>(R.id.btnTokenKeepAlive).setOnClickListener {
            etPayload.setText("HEAD / HTTP/1.1[crlf]Host: [host][crlf]Connection: Keep-Alive[crlf][crlf]CONNECT [host_port] HTTP/1.1[crlf][crlf]")
        }

        fun readUiConfig(): CustomTunnelConfig {
            val proto = when (rgProto.checkedRadioButtonId) {
                R.id.rbTunHttp -> ProxyProtocol.HTTP
                R.id.rbTunSocks5 -> ProxyProtocol.SOCKS5
                R.id.rbTunSocks4 -> ProxyProtocol.SOCKS4
                else -> ProxyProtocol.HTTPS
            }
            val prev = prefs.customTunnelConfig
            return CustomTunnelConfig(
                enabled = swEnabled.isChecked,
                profileName = prev.profileName,
                countryCode = prev.countryCode,
                operatorName = prev.operatorName,
                protocol = proto,
                serverHost = etHost.text.toString().trim(),
                serverPort = (etPort.text.toString().trim().toIntOrNull() ?: 443).coerceIn(1, 65535),
                sniHost = etSni.text.toString().trim(),
                useTlsSni = swTls.isChecked,
                useWebSocket = swWs.isChecked,
                payloadTemplate = etPayload.text.toString(),
                customMtu = (etMtu.text.toString().trim().toIntOrNull() ?: 1380).coerceIn(1280, 1500),
                customDohUrl = etDoh.text.toString().trim()
            )
        }

        findViewById<TextView>(R.id.btnSaveAndApplyTunnel).setOnClickListener {
            val cfg = readUiConfig()
            prefs.customTunnelConfig = cfg
            if (cfg.enabled && cfg.serverHost.isBlank()) {
                Toast.makeText(this, "Ingresa la IP o dominio de tu servidor antes de activar el túnel", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (cfg.enabled) {
                prefs.vpnMode = VpnMode.PROXY_VPN
            }
            renderModeToggle()
            Toast.makeText(this, "Configuración de túnel guardada", Toast.LENGTH_SHORT).show()
            switchTab(0)
            startVpnWithPermissionCheck()
        }

        findViewById<TextView>(R.id.btnTestTunnelEndpoint).setOnClickListener {
            val cfg = readUiConfig()
            tvTest.text = "Probando conexión a ${cfg.serverHost}:${cfg.serverPort}..."
            lifecycleScope.launch {
                val res = harvester.testCustomEndpoint(cfg.serverHost, cfg.serverPort, cfg.useTlsSni, cfg.sniHost)
                tvTest.text = res
            }
        }

        findViewById<TextView>(R.id.btnExportTunnelUri).setOnClickListener {
            val cfg = readUiConfig()
            prefs.customTunnelConfig = cfg
            val uri = cfg.toShareCode()
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Mahiru Tunnel Config", uri))
            Toast.makeText(this, "Configuración mahiru:// copiada al portapapeles", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnImportTunnelUri).setOnClickListener {
            val input = EditText(this).apply {
                hint = "Pega código mahiru://... o JSON"
                setTextColor(getColor(R.color.text_primary))
                setHintTextColor(getColor(R.color.text_secondary))
            }
            AlertDialog.Builder(this)
                .setTitle("Importar configuración de túnel")
                .setView(input)
                .setPositiveButton("Importar") { _, _ ->
                    val parsed = CustomTunnelConfig.fromShareCode(input.text.toString())
                    if (parsed != null) {
                        prefs.customTunnelConfig = parsed
                        loadTunnelConfigIntoUi(parsed)
                        Toast.makeText(this, "Plantilla importada: ${parsed.profileName}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Código inválido", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun loadTunnelConfigIntoUi(cfg: CustomTunnelConfig) {
        findViewById<Switch>(R.id.swTunnelEnabled).isChecked = cfg.enabled
        findViewById<TextView>(R.id.tvActiveTemplateName).text = "Plantilla: ${cfg.profileName} (${cfg.operatorName})"
        findViewById<EditText>(R.id.etTunnelHost).setText(cfg.serverHost)
        findViewById<EditText>(R.id.etTunnelPort).setText(cfg.serverPort.toString())
        findViewById<EditText>(R.id.etTunnelSni).setText(cfg.sniHost)
        val rgProto = findViewById<RadioGroup>(R.id.rgTunnelProtocol)
        val checkedProto = when (cfg.protocol) {
            ProxyProtocol.HTTP -> R.id.rbTunHttp
            ProxyProtocol.SOCKS5 -> R.id.rbTunSocks5
            ProxyProtocol.SOCKS4 -> R.id.rbTunSocks4
            else -> R.id.rbTunHttps
        }
        rgProto.check(checkedProto)
        findViewById<Switch>(R.id.swTunnelTlsSni).isChecked = cfg.useTlsSni
        findViewById<Switch>(R.id.swTunnelWs).isChecked = cfg.useWebSocket
        findViewById<EditText>(R.id.etTunnelMtu).setText(cfg.customMtu.toString())
        findViewById<EditText>(R.id.etTunnelDoh).setText(cfg.customDohUrl)
        findViewById<EditText>(R.id.etTunnelPayload).setText(cfg.payloadTemplate)
    }

    private fun handleCountryToggle(country: CountryInfo) {
        val cc = country.code
        if (cc in expandedCountries) {
            expandedCountries.remove(cc)
            renderCountriesList()
            return
        }
        expandedCountries.add(cc)
        loadingCountries.add(cc)
        renderCountriesList()

        lifecycleScope.launch {
            val found = harvester.findGuaranteedNodesForCountry(cc)
            verifiedCountryNodes[cc] = found
            loadingCountries.remove(cc)
            renderCountriesList()
        }
    }

    private fun renderCountriesList() {
        val activeCodes = harvester.getActiveCountryCodes()
        val baseCountries = when (countryCategory) {
            1 -> WorldCountries.all.filter { it.isStreamingZeroAds }
            2 -> {
                val recentCodes = prefs.getRecentNodes().map { it.countryCode }.distinct()
                if (recentCodes.isEmpty()) WorldCountries.all.take(10)
                else recentCodes.map { WorldCountries.findByCode(it) }
            }
            else -> WorldCountries.all
        }

        val filtered = if (searchQuery.isBlank()) {
            baseCountries
        } else {
            val q = searchQuery.lowercase()
            baseCountries.filter {
                it.nameEs.lowercase().contains(q) ||
                    it.code.lowercase().contains(q) ||
                    it.continent.lowercase().contains(q)
            }
        }

        val sorted = if (sortActiveFirst && countryCategory == 0) {
            filtered.sortedWith(
                compareByDescending<CountryInfo> { harvester.getCachedNodesForCountry(it.code).size }
                    .thenBy { it.nameEs }
            )
        } else if (countryCategory == 0) {
            filtered.sortedBy { it.nameEs }
        } else {
            filtered
        }

        val rows = sorted.map { c ->
            val verified = verifiedCountryNodes[c.code].orEmpty()
            val cached = harvester.getCachedNodesForCountry(c.code)
            CountryUiRow(
                country = c,
                cachedCount = maxOf(cached.size, verified.size),
                expanded = c.code in expandedCountries,
                loading = c.code in loadingCountries,
                nodes = if (verified.isNotEmpty()) verified else cached.take(8)
            )
        }
        countryAdapter.submitList(rows)
        val total = harvester.getPoolTotalCount()
        if (total > 0) {
            findViewById<TextView>(R.id.tvPoolSummary).text =
                "⚡ $total nodos gratis en ${activeCodes.size} países (+Respaldo Regional)"
        }
    }

    private fun setupAdblockTab() {
        val swApps = findViewById<Switch>(R.id.swAdblockApps)
        val swYt = findViewById<Switch>(R.id.swBlockYtSpotify)
        val swPorn = findViewById<Switch>(R.id.swAntiPornGore)
        val swMal = findViewById<Switch>(R.id.swAntiMalware)
        val swTrack = findViewById<Switch>(R.id.swAntiTrackers)

        swApps.isChecked = prefs.adblockApps
        swYt.isChecked = prefs.blockYtSpotify
        swPorn.isChecked = prefs.antiPornGore
        swMal.isChecked = prefs.antiMalware
        swTrack.isChecked = prefs.antiTrackers

        swApps.setOnCheckedChangeListener { _, v -> prefs.adblockApps = v }
        swYt.setOnCheckedChangeListener { _, v -> prefs.blockYtSpotify = v }
        swPorn.setOnCheckedChangeListener { _, v -> prefs.antiPornGore = v }
        swMal.setOnCheckedChangeListener { _, v -> prefs.antiMalware = v }
        swTrack.setOnCheckedChangeListener { _, v -> prefs.antiTrackers = v }

        val rg = findViewById<RadioGroup>(R.id.rgDnsProvider)
        val checkedId = when (prefs.dnsProvider) {
            DnsProvider.CLOUDFLARE_FAST -> R.id.rbDnsCloudflareFast
            DnsProvider.GOOGLE_FAST -> R.id.rbDnsGoogleFast
            DnsProvider.ADGUARD_FAMILY -> R.id.rbDnsAdguardFamily
            DnsProvider.ADGUARD_ADS -> R.id.rbDnsAdguardAds
            DnsProvider.CLOUDFLARE_FAMILY -> R.id.rbDnsCloudflareFamily
            DnsProvider.MULLVAD_FAMILY -> R.id.rbDnsMullvad
            DnsProvider.QUAD9 -> R.id.rbDnsQuad9
        }
        rg.check(checkedId)
        rg.setOnCheckedChangeListener { _, id ->
            prefs.dnsProvider = when (id) {
                R.id.rbDnsCloudflareFast -> DnsProvider.CLOUDFLARE_FAST
                R.id.rbDnsGoogleFast -> DnsProvider.GOOGLE_FAST
                R.id.rbDnsAdguardAds -> DnsProvider.ADGUARD_ADS
                R.id.rbDnsCloudflareFamily -> DnsProvider.CLOUDFLARE_FAMILY
                R.id.rbDnsMullvad -> DnsProvider.MULLVAD_FAMILY
                R.id.rbDnsQuad9 -> DnsProvider.QUAD9
                else -> DnsProvider.ADGUARD_FAMILY
            }
            if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
        }

        val etDomain = findViewById<EditText>(R.id.etCustomDomainBlock)
        findViewById<TextView>(R.id.btnAddBlockedDomain).setOnClickListener {
            val d = etDomain.text.toString().trim()
            if (d.contains(".")) {
                prefs.addCustomBlockedDomain(d)
                BlocklistEngine.syncCustomDomains(prefs.customBlockedDomains)
                etDomain.setText("")
                Toast.makeText(this, "Dominio bloqueado: $d", Toast.LENGTH_SHORT).show()
                updateAdblockLogUi()
            } else {
                Toast.makeText(this, "Escribe un dominio válido (ej. ads.ejemplo.com)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateAdblockLogUi() {
        findViewById<TextView>(R.id.tvAdblockCounterBig).text =
            "${BlocklistEngine.totalBlocked.get()} anuncios y amenazas bloqueados"
        val logs = BlocklistEngine.getRecentLog()
        findViewById<TextView>(R.id.tvBlockedLog).text = if (logs.isEmpty()) {
            "Registro en vivo: activa la VPN o Internet Propia para interceptar DNS.\nLista negra personal: ${prefs.customBlockedDomains.size} dominios."
        } else {
            "Últimos bloqueos en vivo:\n" + logs.take(12).joinToString("\n")
        }
    }

    private fun setupSecurityTab() {
        val swGeo = findViewById<Switch>(R.id.swAntiGeoTelemetry)
        val swIpv6 = findViewById<Switch>(R.id.swBlockIpv6Leak)
        val swDnsLeak = findViewById<Switch>(R.id.swDnsLeakGuard)
        val swRotate = findViewById<Switch>(R.id.swAutoRotateIp)
        val swBypass = findViewById<Switch>(R.id.swWifiBypass)
        val swKill = findViewById<Switch>(R.id.swKillSwitch)
        val swFail = findViewById<Switch>(R.id.swAutoFailover)
        val swGame = findViewById<Switch>(R.id.swGameLowLatency)
        val swDirectGame = findViewById<Switch>(R.id.swDirectGameBypass)
        val swLite = findViewById<Switch>(R.id.swUltraLiteMode)

        swGeo.isChecked = prefs.antiGeoTelemetry
        swIpv6.isChecked = prefs.blockIpv6Leak
        swDnsLeak.isChecked = prefs.dnsLeakGuard
        swRotate.isChecked = prefs.autoRotateIp
        swBypass.isChecked = prefs.wifiBypass
        swKill.isChecked = prefs.killSwitch
        swFail.isChecked = prefs.autoFailover
        swGame.isChecked = prefs.gameLowLatency
        swDirectGame.isChecked = prefs.directGameBypass
        swLite.isChecked = prefs.ultraLiteMode

        swGeo.setOnCheckedChangeListener { _, v -> prefs.antiGeoTelemetry = v }
        swIpv6.setOnCheckedChangeListener { _, v -> prefs.blockIpv6Leak = v }
        swDnsLeak.setOnCheckedChangeListener { _, v -> prefs.dnsLeakGuard = v }
        swRotate.setOnCheckedChangeListener { _, v -> prefs.autoRotateIp = v }
        swBypass.setOnCheckedChangeListener { _, v -> prefs.wifiBypass = v }
        swKill.setOnCheckedChangeListener { _, v -> prefs.killSwitch = v }
        swFail.setOnCheckedChangeListener { _, v -> prefs.autoFailover = v }
        swGame.setOnCheckedChangeListener { _, v ->
            prefs.gameLowLatency = v
            if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
        }
        swDirectGame.setOnCheckedChangeListener { _, v ->
            prefs.directGameBypass = v
            val msg = if (v) "Free Fire en red directa (sin túnel VPN)" else "Free Fire dentro del túnel (controles flotantes activos)"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
        }
        swLite.setOnCheckedChangeListener { _, v -> prefs.ultraLiteMode = v }

        findViewById<TextView>(R.id.btnRunSecurityAudit).setOnClickListener {
            runSecurityAndAntiGeoAudit()
        }

        findViewById<TextView>(R.id.btnOpenAndroidVpnSettings).setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                .onFailure { Toast.makeText(this, "Abre Ajustes > Red > VPN", Toast.LENGTH_SHORT).show() }
        }

        findViewById<TextView>(R.id.btnToggleOverlaySec).setOnClickListener { toggleFloatingController() }
        findViewById<TextView>(R.id.btnPickSplitApps).setOnClickListener { openSplitAppPickerDialog() }

        findViewById<TextView>(R.id.btnExportJson).setOnClickListener {
            val json = prefs.exportAllToJson(harvester.getAllPoolNodes())
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("MahiruShiinaVPN JSON", json))
            Toast.makeText(this, "JSON con servidores y config copiado al portapapeles", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnResetCache).setOnClickListener {
            prefs.clearPoolCache()
            verifiedCountryNodes.clear()
            Toast.makeText(this, "Caché limpiada. Actualizando nodos...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                harvester.harvestGlobalMegaPool()
                renderCountriesList()
            }
        }
        updateTargetAppsLabel()
    }

    private fun runSecurityAndAntiGeoAudit() {
        val tv = findViewById<TextView>(R.id.tvPrivacyAudit)
        tv.text = "Auditando red Wi-Fi, GPS, IPv6 y DNS..."
        lifecycleScope.launch {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val netType = when {
                caps == null -> "Sin red"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos Móviles 4G/5G"
                else -> "Otra Red"
            }
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val gpsOn = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            val tz = TimeZone.getDefault().id
            val ipReport = harvester.auditPublicIp()
            val gpsWarn = if (gpsOn) "⚠ GPS del celular ENCENDIDO (apágalo para máximo anonimato)" else "✅ GPS apagado (oculto)"
            tv.text = "Red: $netType • DNS: ${prefs.dnsProvider.label}\nIPv6 Leak Block: ${if (prefs.blockIpv6Leak) "ACTIVO" else "OFF"}\nZona horaria celular: $tz\n$gpsWarn\n\n$ipReport"
        }
    }

    private fun showAddCustomProxyDialog() {
        val input = EditText(this).apply {
            hint = "socks5://ip:puerto o ip:puerto (ej. 1.2.3.4:1080)"
            setTextColor(getColor(R.color.text_primary))
            setHintTextColor(getColor(R.color.text_secondary))
        }
        AlertDialog.Builder(this)
            .setTitle("Añadir servidor proxy propio")
            .setView(input)
            .setPositiveButton("Añadir y Conectar") { _, _ ->
                val raw = input.text.toString().trim()
                val proto = when {
                    raw.startsWith("socks5://", true) -> ProxyProtocol.SOCKS5
                    raw.startsWith("socks4://", true) -> ProxyProtocol.SOCKS4
                    raw.startsWith("https://", true) -> ProxyProtocol.HTTPS
                    else -> ProxyProtocol.HTTP
                }
                val clean = raw.substringAfter("://")
                val parts = clean.split(":")
                val host = parts.getOrNull(0)?.trim().orEmpty()
                val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: -1
                if (host.isNotBlank() && port in 1..65535) {
                    val node = ProxyNode(
                        id = "CUSTOM_${host}_$port",
                        host = host,
                        port = port,
                        protocol = proto,
                        countryCode = "US",
                        countryName = "Personalizado",
                        source = "Manual",
                        pingMs = 60,
                        verified = true
                    )
                    prefs.addCustomNode(node)
                    prefs.vpnMode = VpnMode.PROXY_VPN
                    prefs.saveSelectedNode(node)
                    renderModeToggle()
                    startVpnWithPermissionCheck()
                } else {
                    Toast.makeText(this, "Formato inválido. Usa ip:puerto", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openSplitAppPickerDialog() {
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map { it.packageName to pm.getApplicationLabel(it).toString() }
                    .sortedBy { it.second.lowercase() }
            }
            val names = apps.map { "${it.second}\n(${it.first})" }.toTypedArray()
            val selectedSet = prefs.splitTargetPackages.toMutableSet()
            val checked = BooleanArray(apps.size) { apps[it].first in selectedSet }

            AlertDialog.Builder(this@MainActivity)
                .setTitle("🎯 Elegir Juegos/Apps (vacío = Todas)")
                .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                    val pkg = apps[which].first
                    if (isChecked) selectedSet.add(pkg) else selectedSet.remove(pkg)
                }
                .setNeutralButton("Todas las apps") { _, _ ->
                    prefs.splitTargetPackages = emptySet()
                    updateTargetAppsLabel()
                    if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
                }
                .setPositiveButton("Guardar") { _, _ ->
                    prefs.splitTargetPackages = selectedSet
                    updateTargetAppsLabel()
                    if (MahiruVpnService.isRunning) startVpnWithPermissionCheck()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun updateTargetAppsLabel() {
        val set = prefs.splitTargetPackages
        val tv = findViewById<TextView>(R.id.tvTargetAppStatus)
        tv.text = if (set.isEmpty()) {
            "Aplicando a: Todas las aplicaciones del dispositivo"
        } else {
            "Solo a ${set.size} app(s) seleccionadas (Juegos/Split Tunnel)"
        }
    }

    private fun openFloatButtonsConfigDialog() {
        val dlgView = layoutInflater.inflate(R.layout.dialog_float_config, null)
        val tvTp = dlgView.findViewById<TextView>(R.id.tvCfgTpLabel)
        val sbTp = dlgView.findViewById<SeekBar>(R.id.sbCfgTpSec)
        val tvLag = dlgView.findViewById<TextView>(R.id.tvCfgLagLabel)
        val sbLag = dlgView.findViewById<SeekBar>(R.id.sbCfgLagMs)
        val tvSize = dlgView.findViewById<TextView>(R.id.tvCfgSizeLabel)
        val sbSize = dlgView.findViewById<SeekBar>(R.id.sbCfgSize)
        val cInf = dlgView.findViewById<TextView>(R.id.chipCfgInf)
        val c3 = dlgView.findViewById<TextView>(R.id.chipCfg3s)
        val c5 = dlgView.findViewById<TextView>(R.id.chipCfg5s)
        val c8 = dlgView.findViewById<TextView>(R.id.chipCfg8s)
        val c10 = dlgView.findViewById<TextView>(R.id.chipCfg10s)
        val dBoth = dlgView.findViewById<TextView>(R.id.btnCfgDirBoth)
        val dTx = dlgView.findViewById<TextView>(R.id.btnCfgDirTx)
        val dRx = dlgView.findViewById<TextView>(R.id.btnCfgDirRx)

        var tpMs = prefs.teleportDurationMs
        var lagMs = prefs.fakeLagMsPref
        var lagLoss = prefs.fakeLagLossPref
        var btnSizeDp = prefs.floatBtnSizeDp
        var dir = prefs.netDirectionPref

        fun renderTpLabel() {
            tvTp.text = if (tpMs <= 0L) {
                "Teleport: Manual (∞ Play/Pausa)"
            } else {
                String.format("Teleport: %.1fs (o toca de nuevo para Play)", tpMs / 1000.0)
            }
            val map = listOf(cInf to 0L, c3 to 3000L, c5 to 5000L, c8 to 8000L, c10 to 10500L)
            map.forEach { (btn, v) ->
                if (tpMs == v) {
                    btn.setBackgroundResource(R.drawable.bg_pill_gold)
                    btn.setTextColor(getColor(R.color.text_dark))
                } else {
                    btn.setBackgroundResource(R.drawable.bg_pill_dark)
                    btn.setTextColor(getColor(R.color.gold_accent))
                }
            }
        }

        fun renderLagLabel() {
            tvLag.text = "Fake Lag: $lagMs ms | Loss: $lagLoss%"
        }

        fun renderSizeLabel() {
            val tag = when {
                btnSizeDp <= 39 -> "mini"
                btnSizeDp <= 48 -> "pequeño"
                btnSizeDp <= 56 -> "mediano"
                else -> "grande"
            }
            tvSize.text = "Tamaño de botones: ${btnSizeDp}dp ($tag)"
        }

        fun renderDir() {
            listOf(dBoth to NetDirection.BOTH, dTx to NetDirection.TX_ONLY, dRx to NetDirection.RX_ONLY).forEach { (btn, d) ->
                if (dir == d) {
                    btn.setBackgroundResource(R.drawable.bg_pill_gold)
                    btn.setTextColor(getColor(R.color.text_dark))
                } else {
                    btn.setBackgroundResource(R.drawable.bg_pill_dark)
                    btn.setTextColor(getColor(R.color.text_secondary))
                }
            }
        }

        sbTp.progress = (tpMs / 500L).toInt().coerceIn(0, 40)
        sbLag.progress = ((lagMs / 100) - 1).coerceIn(0, 24)
        sbSize.progress = (btnSizeDp - 34).coerceIn(0, 30)
        renderTpLabel()
        renderLagLabel()
        renderSizeLabel()
        renderDir()

        sbTp.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tpMs = progress * 500L
                renderTpLabel()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        cInf.setOnClickListener { tpMs = 0L; sbTp.progress = 0; renderTpLabel() }
        c3.setOnClickListener { tpMs = 3000L; sbTp.progress = 6; renderTpLabel() }
        c5.setOnClickListener { tpMs = 5000L; sbTp.progress = 10; renderTpLabel() }
        c8.setOnClickListener { tpMs = 8000L; sbTp.progress = 16; renderTpLabel() }
        c10.setOnClickListener { tpMs = 10500L; sbTp.progress = 21; renderTpLabel() }

        sbLag.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                lagMs = ((progress + 1) * 100).coerceIn(100, 2500)
                lagLoss = (progress * 4 + 9).coerceIn(5, 90)
                renderLagLabel()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        sbSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                btnSizeDp = (34 + progress).coerceIn(34, 64)
                renderSizeLabel()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        dBoth.setOnClickListener { dir = NetDirection.BOTH; renderDir() }
        dTx.setOnClickListener { dir = NetDirection.TX_ONLY; renderDir() }
        dRx.setOnClickListener { dir = NetDirection.RX_ONLY; renderDir() }

        dlgView.findViewById<TextView>(R.id.btnCfgResetPos).setOnClickListener {
            prefs.resetFloatingButtonPositions()
            if (NetManipulatorState.overlayVisible) {
                startService(Intent(this, FloatingNetControllerService::class.java).apply {
                    action = FloatingNetControllerService.ACTION_RESET_POS
                })
            }
            Toast.makeText(this, "Posición de los 2 botones restablecida", Toast.LENGTH_SHORT).show()
        }

        AlertDialog.Builder(this)
            .setTitle("Configurar botones TP y Fake Lag")
            .setView(dlgView)
            .setPositiveButton("Guardar") { _, _ ->
                prefs.teleportDurationMs = tpMs
                prefs.fakeLagMsPref = lagMs
                prefs.fakeLagLossPref = lagLoss
                prefs.floatBtnSizeDp = btnSizeDp
                prefs.netDirectionPref = dir
                NetManipulatorState.syncFromPrefs(prefs)
                if (NetManipulatorState.overlayVisible) {
                    startService(Intent(this, FloatingNetControllerService::class.java).apply {
                        action = FloatingNetControllerService.ACTION_UPDATE_SIZE
                    })
                }
                Toast.makeText(this, "Configuración guardada (${btnSizeDp}dp)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun toggleFloatingController(forceShow: Boolean = false) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa 'Mostrar sobre otras apps' para el Botón Flotante", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            return
        }
        val show = if (forceShow) true else !NetManipulatorState.overlayVisible
        val intent = Intent(this, FloatingNetControllerService::class.java).apply {
            action = if (show) FloatingNetControllerService.ACTION_SHOW else FloatingNetControllerService.ACTION_HIDE
        }
        if (show) {
            ContextCompat.startForegroundService(this, intent)
            Toast.makeText(this, "2 botones flotantes (TP y Fake Lag) activados", Toast.LENGTH_SHORT).show()
        } else {
            startService(intent)
            Toast.makeText(this, "Botones flotantes cerrados", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startVpnWithPermissionCheck() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startVpnServiceNow()
        }
    }

    private fun startVpnServiceNow() {
        val intent = Intent(this, MahiruVpnService::class.java).apply {
            action = MahiruVpnService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopVpnService() {
        val intent = Intent(this, MahiruVpnService::class.java).apply {
            action = MahiruVpnService.ACTION_STOP
        }
        startService(intent)
    }

    private fun refreshSelectedServerCard() {
        val tvFlag = findViewById<TextView>(R.id.tvSelectedFlag)
        val tvName = findViewById<TextView>(R.id.tvSelectedName)
        val tvMeta = findViewById<TextView>(R.id.tvSelectedMeta)

        if (prefs.vpnMode == VpnMode.DIRECT_WIFI) {
            tvFlag.text = "⚡"
            tvName.text = "Internet Propia (Wi-Fi / Datos)"
            tvMeta.text = "Anti-999 + AdBlock + DNS ${prefs.dnsProvider.label}"
            return
        }

        val tun = prefs.customTunnelConfig
        if (tun.enabled && tun.serverHost.isNotBlank()) {
            tvFlag.text = "📡"
            tvName.text = "Túnel: ${tun.operatorName} (${tun.protocol.label})"
            tvMeta.text = "${tun.serverHost}:${tun.serverPort} • MTU ${tun.customMtu}"
            return
        }

        val node = prefs.getSelectedNode()
        if (node == null) {
            tvFlag.text = "🌐"
            tvName.text = "Auto-Mejor Nodo Gratis"
            tvMeta.text = "Toca para elegir país o pulsa ⚡ Auto"
        } else {
            val info = WorldCountries.findByCode(node.countryCode)
            tvFlag.text = info.flag
            tvName.text = "${node.countryName} (${node.protocol.label})"
            tvMeta.text = "${node.displayAddress()} • ${node.pingMs}ms • ${node.source}"
        }
    }

    private fun observeTelemetry() {
        lifecycleScope.launch {
            NetManipulatorState.telemetry.collectLatest { tel ->
                renderTelemetry(tel)
            }
        }
    }

    private fun renderTelemetry(tel: LiveTelemetry) {
        val orb = findViewById<FrameLayout>(R.id.btnConnectOrb)
        val ivIcon = findViewById<ImageView>(R.id.ivOrbIcon)
        val tvState = findViewById<TextView>(R.id.tvOrbState)
        val tvDetail = findViewById<TextView>(R.id.tvConnectionDetail)

        when {
            tel.connecting -> {
                orb.setBackgroundResource(R.drawable.bg_orb_idle)
                ivIcon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_amber))
                tvState.text = "CONECTANDO..."
                tvDetail.text = tel.statusText
            }
            tel.connected -> {
                val pingTxt = if (tel.livePingMs > 0) " • Ping ${tel.livePingMs}ms" else ""
                orb.setBackgroundResource(R.drawable.bg_orb_connected)
                ivIcon.imageTintList = ColorStateList.valueOf(getColor(if (tel.proxyBypassed) R.color.status_amber else R.color.status_green))
                tvState.text = if (tel.proxyBypassed) "FAILOVER" else "PROTEGIDO"
                tvDetail.text = if (tel.proxyBypassed) {
                    "Proxy lento omitido • Ruta directa estable$pingTxt"
                } else {
                    "${tel.statusText}$pingTxt"
                }
            }
            else -> {
                orb.setBackgroundResource(R.drawable.bg_orb_idle)
                ivIcon.imageTintList = ColorStateList.valueOf(getColor(R.color.gold_accent))
                tvState.text = "CONECTAR"
                tvDetail.text = "Listo • Red Normal + 47 fuentes + GeoIP"
            }
        }

        findViewById<TextView>(R.id.tvStatDown).text = formatSpeed(tel.downBytesPerSec)
        findViewById<TextView>(R.id.tvStatUp).text = formatSpeed(tel.upBytesPerSec)
        findViewById<TextView>(R.id.tvStatBlocked).text = tel.totalBlocked.toString()
        if (currentTab == 3) updateAdblockLogUi()
    }

    private fun startSessionClock() {
        timerJob?.cancel()
        timerJob = lifecycleScope.launch {
            while (isActive) {
                val tel = NetManipulatorState.telemetry.value
                val tvTimer = findViewById<TextView>(R.id.tvSessionTimer)
                if (tel.connected && tel.connectedSinceMs > 0L) {
                    val secs = ((System.currentTimeMillis() - tel.connectedSinceMs) / 1000L).coerceAtLeast(0L)
                    val h = secs / 3600
                    val m = (secs % 3600) / 60
                    val s = secs % 60
                    tvTimer.text = String.format("%02d:%02d:%02d", h, m, s)
                } else {
                    tvTimer.text = "00:00:00"
                }
                delay(1000L)
            }
        }
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        return when {
            bytesPerSec >= 1024 * 1024 -> String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024 -> String.format("%.1f KB/s", bytesPerSec / 1024.0)
            else -> "$bytesPerSec B/s"
        }
    }
}
