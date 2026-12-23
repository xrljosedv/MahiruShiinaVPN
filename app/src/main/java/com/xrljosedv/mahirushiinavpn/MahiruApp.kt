package com.xrljosedv.mahirushiinavpn

import android.app.Application
import com.xrljosedv.mahirushiinavpn.data.AppPrefs
import com.xrljosedv.mahirushiinavpn.data.BlocklistEngine

class MahiruApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = AppPrefs(this)
        BlocklistEngine.syncCustomDomains(prefs.customBlockedDomains)
    }
}
