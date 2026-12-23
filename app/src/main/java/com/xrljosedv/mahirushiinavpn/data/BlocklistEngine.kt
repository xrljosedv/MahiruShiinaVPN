package com.xrljosedv.mahirushiinavpn.data

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicLong

object BlocklistEngine {
    val totalBlocked = AtomicLong(0L)
    private val recentBlocked = ConcurrentLinkedDeque<String>()
    private val customDomains = ConcurrentHashMap.newKeySet<String>()

    private val gameCoreWhitelist = setOf(
        "garena.com", "garenanow.com", "garenagames.com", "freefiremobile.com",
        "freefireth.com", "freefireind.in", "freefire.com", "ggblueshark.com",
        "ggpolarbear.com", "ggwhitehawk.com", "ggbluefox.com", "sea.com",
        "shop2game.com", "agora.io", "agoralab.co", "vivox.com",
        "cloudfront.net", "akamaized.net", "firebaseio.com",
        "firebaseinstallations.googleapis.com", "firebaseremoteconfig.googleapis.com",
        "crashlytics.com", "connectivitycheck.gstatic.com", "clients3.google.com",
        "accounts.google.com", "oauth2.googleapis.com", "graph.facebook.com",
        "api.vk.com", "gstatic.com", "googleapis.com"
    )

    private val adDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com", "admob.com",
        "unityads.unity3d.com", "applovin.com", "applvn.com", "ironsrc.com",
        "vungle.com", "pangle.io", "pangleglobal.com", "startappservice.com",
        "chartboost.com", "inmobi.com", "mopub.com", "tapjoy.com", "fyber.com",
        "adcolony.com", "taboola.com", "outbrain.com", "criteo.com", "pubmatic.com",
        "rubiconproject.com", "openx.net", "adnxs.com", "amazon-adsystem.com",
        "facebook.com.ads", "an.facebook.com", "ads.tiktok.com", "ads-sg.tiktok.com",
        "ads.twitter.com", "ads.pinterest.com", "ads.snapchat.com", "mintegral.com",
        "rayjump.com", "liftoff.io", "kidoz.net", "supersonicads.com", "flurry.com",
        "popads.net", "propellerads.com", "exoclick.com", "juicyads.com", "adsterra.com"
    )

    private val ytSpotifyAdDomains = setOf(
        "adeventtracker.spotify.com", "ads-fa.spotify.com", "analytics.spotify.com",
        "audio-sp-sto.spotify.com", "audio4-fa.scdn.co", "crashdump.spotify.com",
        "desktop.spotify.com", "heads-fa.spotify.com", "log.spotify.com",
        "pixel.spotify.com", "weblb-wg.gslb.spotify.com", "gads.pubmatic.com",
        "googleads.g.doubleclick.net", "static.doubleclick.net", "ad.doubleclick.net",
        "pubads.g.doubleclick.net", "securepubads.g.doubleclick.net",
        "s0.2mdn.net", "ads.youtube.com", "tpc.googlesyndication.com"
    )

    private val adultGoreDomains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com",
        "youporn.com", "tube8.com", "spankbang.com", "chaturbate.com", "stripchat.com",
        "bongacams.com", "livejasmin.com", "onlyfans.com", "eporner.com", "beeg.com",
        "rule34.xxx", "nhentai.net", "hanime.tv", "hentaihaven.xxx", "brazzers.com",
        "bangbros.com", "realitykings.com", "motherless.com", "bestgore.com",
        "bestgore.fun", "kaotic.com", "theync.com", "crazyshit.com", "goregrish.com",
        "watchpeopledie.tv", "seegore.com", "goredb.com", "elblogdelnarco.com",
        "blogdelnarco.com", "hoodsite.com", "documentingreality.com", "heavy-r.com"
    )

    private val malwareDomains = setOf(
        "coinhive.com", "coin-hive.com", "cryptoloot.pro", "jsecoin.com",
        "minero.cc", "webminepool.com", "authedmine.com", "malware.wicar.org",
        "testsafebrowsing.appspot.com", "eicar.org", "phishing.test"
    )

    private val geoTrackerDomains = setOf(
        "location.services.mozilla.com", "gsp-ssl.ls.apple.com", "gs-loc.apple.com",
        "supl.google.com", "supl.sonyericsson.com", "skyhookwireless.com",
        "api.skyhookwireless.com", "appsflyer.com", "appsflyersdk.com",
        "adjust.com", "branch.io", "app.link", "mixpanel.com", "amplitude.com",
        "segment.io", "segment.com", "bugsnag.com", "sentry.io", "kochava.com",
        "singular.net", "onesignal.com", "clevertap.com", "braze.com",
        "metrics.icloud.com", "telemetry.mozilla.org", "vortex.data.microsoft.com",
        "mobile.events.data.microsoft.com", "samsungcloudsolution.com", "metrics.data.hicloud.com"
    )

    fun syncCustomDomains(domains: Set<String>) {
        customDomains.clear()
        customDomains.addAll(domains.map { it.lowercase().trim() })
    }

    fun shouldBlock(rawDomain: String, prefs: AppPrefs): String? {
        val domain = rawDomain.lowercase().trim().trimEnd('.')
        if (domain.isEmpty()) return null

        if (matchesSet(domain, customDomains)) return record(domain, "Lista Negra")
        if (matchesSet(domain, gameCoreWhitelist)) return null

        if (prefs.antiPornGore && (matchesSet(domain, adultGoreDomains) ||
                domain.contains("porn") || domain.contains("xvideo") || domain.contains("xnxx") ||
                domain.contains("hentai") || domain.contains("bestgore") || domain.contains("seegore"))) {
            return record(domain, "Anti-Porn/Gore")
        }
        if (prefs.blockYtSpotify && matchesSet(domain, ytSpotifyAdDomains)) {
            return record(domain, "YT/Spotify Ad")
        }
        if (prefs.adblockApps && (matchesSet(domain, adDomains) ||
                domain.startsWith("ads.") || domain.startsWith("ad.") || domain.startsWith("adserver."))) {
            return record(domain, "AdBlock")
        }
        if (prefs.antiMalware && matchesSet(domain, malwareDomains)) {
            return record(domain, "Anti-Malware")
        }
        if (!prefs.gameLowLatency && (prefs.antiTrackers || prefs.antiGeoTelemetry) && matchesSet(domain, geoTrackerDomains)) {
            return record(domain, "Anti-Ubicación")
        }
        return null
    }

    private fun matchesSet(domain: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        if (domain in set) return true
        var idx = domain.indexOf('.')
        while (idx != -1) {
            val sub = domain.substring(idx + 1)
            if (sub in set) return true
            idx = domain.indexOf('.', idx + 1)
        }
        return false
    }

    private fun record(domain: String, reason: String): String {
        totalBlocked.incrementAndGet()
        recentBlocked.addFirst("[$reason] $domain")
        while (recentBlocked.size > 40) {
            recentBlocked.pollLast()
        }
        return reason
    }

    fun getRecentLog(): List<String> = recentBlocked.toList()
}
