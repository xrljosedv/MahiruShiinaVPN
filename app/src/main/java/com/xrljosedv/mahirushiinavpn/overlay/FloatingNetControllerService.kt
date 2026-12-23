package com.xrljosedv.mahirushiinavpn.overlay

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.xrljosedv.mahirushiinavpn.MainActivity
import com.xrljosedv.mahirushiinavpn.R
import com.xrljosedv.mahirushiinavpn.data.AppPrefs
import com.xrljosedv.mahirushiinavpn.data.NetActionMode
import com.xrljosedv.mahirushiinavpn.data.NetManipulatorState
import com.xrljosedv.mahirushiinavpn.vpn.MahiruVpnService
import kotlin.math.abs

class FloatingNetControllerService : Service() {
    companion object {
        const val ACTION_SHOW = "com.xrljosedv.mahirushiinavpn.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.xrljosedv.mahirushiinavpn.OVERLAY_HIDE"
        const val ACTION_PLAY = "com.xrljosedv.mahirushiinavpn.OVERLAY_PLAY"
        const val ACTION_RESET_POS = "com.xrljosedv.mahirushiinavpn.OVERLAY_RESET_POS"
        const val ACTION_UPDATE_SIZE = "com.xrljosedv.mahirushiinavpn.OVERLAY_UPDATE_SIZE"
        const val CHANNEL_ID = "mahiru_overlay_channel"
        const val NOTIF_ID = 1002
    }

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: AppPrefs

    private var tpView: View? = null
    private var tpParams: WindowManager.LayoutParams? = null
    private var lagView: View? = null
    private var lagParams: WindowManager.LayoutParams? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private val uiTicker = object : Runnable {
        override fun run() {
            updateButtonsUi()
            uiHandler.postDelayed(this, 160L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = AppPrefs(this)
        NetManipulatorState.syncFromPrefs(prefs)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlaysAndStop()
                return START_NOT_STICKY
            }
            ACTION_PLAY -> {
                NetManipulatorState.setPlay(resetHeld = true)
                updateButtonsUi()
                return START_STICKY
            }
            ACTION_RESET_POS -> {
                prefs.resetFloatingButtonPositions()
                applyDefaultPositions()
                return START_STICKY
            }
            ACTION_UPDATE_SIZE -> {
                applySizeToExistingButtons()
                return START_STICKY
            }
        }
        NetManipulatorState.syncFromPrefs(prefs)
        startForegroundSafe()
        if (tpView == null || lagView == null) {
            createTwoButtons()
        } else {
            applySizeToExistingButtons()
        }
        NetManipulatorState.overlayVisible = true
        updateButtonsUi()
        return START_STICKY
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun currentSizeDp(): Int = prefs.floatBtnSizeDp.coerceIn(34, 64)

    private fun currentSizePx(): Int = dp(currentSizeDp()).coerceAtLeast(32)

    private fun windowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun buildParams(xPos: Int, yPos: Int, sizePx: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            sizePx,
            sizePx,
            windowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }
    }

    private fun clampX(x: Int, sizePx: Int): Int {
        val maxX = (resources.displayMetrics.widthPixels - sizePx).coerceAtLeast(0)
        return x.coerceIn(0, maxX)
    }

    private fun clampY(y: Int, sizePx: Int): Int {
        val maxY = (resources.displayMetrics.heightPixels - sizePx).coerceAtLeast(0)
        return y.coerceIn(0, maxY)
    }

    private fun clipOval(target: View) {
        target.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setOval(0, 0, v.width, v.height)
            }
        }
        target.clipToOutline = true
    }

    private fun applyButtonInnerScale(
        root: View,
        avatarId: Int,
        scrimId: Int,
        titleId: Int,
        iconId: Int,
        labelId: Int,
        sizeDp: Int
    ) {
        val pad = dp(if (sizeDp <= 40) 2 else 2)
        root.setPadding(pad, pad, pad, pad)

        val iconPx = dp((sizeDp * 0.32f).toInt().coerceIn(10, 22))
        val ivIcon = root.findViewById<ImageView>(iconId)
        ivIcon.layoutParams = ivIcon.layoutParams.apply {
            width = iconPx
            height = iconPx
        }

        val titleSp = (sizeDp * 0.17f).coerceIn(6.0f, 10.0f)
        val labelSp = (sizeDp * 0.155f).coerceIn(5.5f, 9.0f)
        root.findViewById<TextView>(titleId).setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSp)
        root.findViewById<TextView>(labelId).setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp)

        val avatar = root.findViewById<ImageView>(avatarId)
        val scrim = root.findViewById<View>(scrimId)
        avatar.post { avatar.invalidateOutline() }
        scrim.post { scrim.invalidateOutline() }
    }

    private fun applySizeToExistingButtons() {
        val sizeDp = currentSizeDp()
        val sizePx = dp(sizeDp).coerceAtLeast(32)
        val vTp = tpView
        val pTp = tpParams
        if (vTp != null && pTp != null) {
            pTp.width = sizePx
            pTp.height = sizePx
            pTp.x = clampX(pTp.x, sizePx)
            pTp.y = clampY(pTp.y, sizePx)
            applyButtonInnerScale(
                vTp,
                R.id.ivTpAvatar,
                R.id.vTpScrim,
                R.id.tvTpTitle,
                R.id.ivTpStateIcon,
                R.id.tvTpStateLabel,
                sizeDp
            )
            runCatching { windowManager.updateViewLayout(vTp, pTp) }
        }
        val vLag = lagView
        val pLag = lagParams
        if (vLag != null && pLag != null) {
            pLag.width = sizePx
            pLag.height = sizePx
            pLag.x = clampX(pLag.x, sizePx)
            pLag.y = clampY(pLag.y, sizePx)
            applyButtonInnerScale(
                vLag,
                R.id.ivLagAvatar,
                R.id.vLagScrim,
                R.id.tvLagTitle,
                R.id.ivLagStateIcon,
                R.id.tvLagStateLabel,
                sizeDp
            )
            runCatching { windowManager.updateViewLayout(vLag, pLag) }
        }
    }

    private fun warnIfNotReady(): Boolean {
        if (!MahiruVpnService.isRunning) {
            Toast.makeText(this, "Conecta primero Internet Propia o VPN en la app", Toast.LENGTH_SHORT).show()
            return false
        }
        if (prefs.directGameBypass) {
            Toast.makeText(this, "Desactiva 'Free Fire directo' en Ajustes para que afecte al juego", Toast.LENGTH_LONG).show()
        }
        return true
    }

    private fun createTwoButtons() {
        removeViewsOnly()
        val inflater = LayoutInflater.from(this)
        val sizeDp = currentSizeDp()
        val sizePx = dp(sizeDp).coerceAtLeast(32)

        val defaultTpX = dp(14)
        val defaultTpY = dp(88)
        val defaultLagX = dp(14)
        val defaultLagY = defaultTpY + sizePx + dp(12)

        val startTpX = clampX(if (prefs.tpBtnX >= 0) prefs.tpBtnX else defaultTpX, sizePx)
        val startTpY = clampY(if (prefs.tpBtnY >= 0) prefs.tpBtnY else defaultTpY, sizePx)
        val startLagX = clampX(if (prefs.lagBtnX >= 0) prefs.lagBtnX else defaultLagX, sizePx)
        val startLagY = clampY(if (prefs.lagBtnY >= 0) prefs.lagBtnY else defaultLagY, sizePx)

        val vTp = inflater.inflate(R.layout.overlay_btn_teleport, null)
        val pTp = buildParams(startTpX, startTpY, sizePx)
        clipOval(vTp.findViewById<ImageView>(R.id.ivTpAvatar))
        clipOval(vTp.findViewById<View>(R.id.vTpScrim))
        applyButtonInnerScale(
            vTp,
            R.id.ivTpAvatar,
            R.id.vTpScrim,
            R.id.tvTpTitle,
            R.id.ivTpStateIcon,
            R.id.tvTpStateLabel,
            sizeDp
        )
        attachDragAndTap(
            vTp,
            pTp,
            onTap = {
                if (warnIfNotReady()) {
                    val tpDur = prefs.teleportDurationMs
                    NetManipulatorState.toggleTeleport(tpDur)
                    updateButtonsUi()
                }
            },
            onMoved = { nx, ny ->
                prefs.tpBtnX = nx
                prefs.tpBtnY = ny
            }
        )
        tpView = vTp
        tpParams = pTp
        windowManager.addView(vTp, pTp)

        val vLag = inflater.inflate(R.layout.overlay_btn_fakelag, null)
        val pLag = buildParams(startLagX, startLagY, sizePx)
        clipOval(vLag.findViewById<ImageView>(R.id.ivLagAvatar))
        clipOval(vLag.findViewById<View>(R.id.vLagScrim))
        applyButtonInnerScale(
            vLag,
            R.id.ivLagAvatar,
            R.id.vLagScrim,
            R.id.tvLagTitle,
            R.id.ivLagStateIcon,
            R.id.tvLagStateLabel,
            sizeDp
        )
        attachDragAndTap(
            vLag,
            pLag,
            onTap = {
                if (warnIfNotReady()) {
                    NetManipulatorState.syncFromPrefs(prefs)
                    NetManipulatorState.toggleFakeLag()
                    updateButtonsUi()
                }
            },
            onMoved = { nx, ny ->
                prefs.lagBtnX = nx
                prefs.lagBtnY = ny
            }
        )
        lagView = vLag
        lagParams = pLag
        windowManager.addView(vLag, pLag)

        uiHandler.removeCallbacks(uiTicker)
        uiHandler.post(uiTicker)
    }

    private fun applyDefaultPositions() {
        val sizePx = currentSizePx()
        val pTp = tpParams
        val vTp = tpView
        val defaultTpY = dp(88)
        if (pTp != null && vTp != null) {
            pTp.width = sizePx
            pTp.height = sizePx
            pTp.x = clampX(dp(14), sizePx)
            pTp.y = clampY(defaultTpY, sizePx)
            runCatching { windowManager.updateViewLayout(vTp, pTp) }
        }
        val pLag = lagParams
        val vLag = lagView
        if (pLag != null && vLag != null) {
            pLag.width = sizePx
            pLag.height = sizePx
            pLag.x = clampX(dp(14), sizePx)
            pLag.y = clampY(defaultTpY + sizePx + dp(12), sizePx)
            runCatching { windowManager.updateViewLayout(vLag, pLag) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val sizePx = currentSizePx()
        tpParams?.let { p ->
            p.width = sizePx
            p.height = sizePx
            p.x = clampX(p.x, sizePx)
            p.y = clampY(p.y, sizePx)
            tpView?.let { v -> runCatching { windowManager.updateViewLayout(v, p) } }
        }
        lagParams?.let { p ->
            p.width = sizePx
            p.height = sizePx
            p.x = clampX(p.x, sizePx)
            p.y = clampY(p.y, sizePx)
            lagView?.let { v -> runCatching { windowManager.updateViewLayout(v, p) } }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTap(
        target: View,
        params: WindowManager.LayoutParams,
        onTap: () -> Unit,
        onMoved: (Int, Int) -> Unit
    ) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (moved) {
                        val sizePx = params.width.coerceAtLeast(32)
                        params.x = clampX(initX + dx, sizePx)
                        params.y = clampY(initY + dy, sizePx)
                        runCatching { windowManager.updateViewLayout(target, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onTap()
                    } else {
                        onMoved(params.x, params.y)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun updateButtonsUi() {
        val mode = NetManipulatorState.checkTimerExpiry()
        val leftMs = NetManipulatorState.remainingMs()
        val vpnOn = MahiruVpnService.isRunning

        tpView?.let { v ->
            val root = v.findViewById<FrameLayout>(R.id.btnFloatTeleportRoot)
            val icon = v.findViewById<ImageView>(R.id.ivTpStateIcon)
            val label = v.findViewById<TextView>(R.id.tvTpStateLabel)
            when {
                !vpnOn -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_lag)
                    icon.setImageResource(R.drawable.ic_power)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_amber))
                    label.text = "OFF"
                    label.setTextColor(getColor(R.color.status_amber))
                }
                mode == NetActionMode.TELEPORT -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_tp)
                    icon.setImageResource(R.drawable.ic_pause_bars)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_purple))
                    label.text = if (leftMs > 0L) String.format("%.1fs", leftMs / 1000.0) else "PAUSA"
                    label.setTextColor(getColor(R.color.status_purple))
                }
                else -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_play)
                    icon.setImageResource(R.drawable.ic_play_tri)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_green))
                    label.text = "PLAY"
                    label.setTextColor(getColor(R.color.text_primary))
                }
            }
        }

        lagView?.let { v ->
            val root = v.findViewById<FrameLayout>(R.id.btnFloatFakeLagRoot)
            val icon = v.findViewById<ImageView>(R.id.ivLagStateIcon)
            val label = v.findViewById<TextView>(R.id.tvLagStateLabel)
            when {
                !vpnOn -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_lag)
                    icon.setImageResource(R.drawable.ic_power)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_amber))
                    label.text = "OFF"
                    label.setTextColor(getColor(R.color.status_amber))
                }
                mode == NetActionMode.FAKE_LAG -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_lag)
                    icon.setImageResource(R.drawable.ic_pause_bars)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_amber))
                    val sec = NetManipulatorState.fakeLagMs.get() / 1000.0
                    label.text = if (sec >= 1.0) String.format("%.1fs", sec) else "${NetManipulatorState.fakeLagMs.get()}ms"
                    label.setTextColor(getColor(R.color.status_amber))
                }
                else -> {
                    root.setBackgroundResource(R.drawable.bg_bubble_play)
                    icon.setImageResource(R.drawable.ic_play_tri)
                    icon.imageTintList = ColorStateList.valueOf(getColor(R.color.status_green))
                    label.text = "PLAY"
                    label.setTextColor(getColor(R.color.text_primary))
                }
            }
        }
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Botones Flotantes TP / Fake Lag", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val playIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingNetControllerService::class.java).apply { action = ACTION_PLAY },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hideIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingNetControllerService::class.java).apply { action = ACTION_HIDE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Botones Mahiru Activos")
            .setContentText("TP y Fake Lag listos (1 toque Play/Pausa)")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .addAction(0, "Play Normal", playIntent)
            .addAction(0, "Cerrar", hideIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun removeViewsOnly() {
        tpView?.let { runCatching { windowManager.removeView(it) } }
        tpView = null
        tpParams = null
        lagView?.let { runCatching { windowManager.removeView(it) } }
        lagView = null
        lagParams = null
    }

    private fun removeOverlaysAndStop() {
        NetManipulatorState.setPlay(resetHeld = true)
        NetManipulatorState.overlayVisible = false
        uiHandler.removeCallbacks(uiTicker)
        removeViewsOnly()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        NetManipulatorState.overlayVisible = false
        uiHandler.removeCallbacks(uiTicker)
        removeViewsOnly()
        super.onDestroy()
    }
}
