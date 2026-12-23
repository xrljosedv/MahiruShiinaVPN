package com.xrljosedv.mahirushiinavpn.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object NetManipulatorState {
    private val _telemetry = MutableStateFlow(LiveTelemetry())
    val telemetry: StateFlow<LiveTelemetry> = _telemetry

    val actionMode = AtomicReference(NetActionMode.PLAY)
    val direction = AtomicReference(NetDirection.BOTH)
    val freezeDurationMs = AtomicLong(0L)
    val actionExpiresAtMs = AtomicLong(0L)
    val fakeLagMs = AtomicInteger(1000)
    val packetLossPercent = AtomicInteger(45)
    val heldPacketsCount = AtomicLong(0L)
    val lagEpoch = AtomicLong(0L)
    @Volatile
    var overlayVisible: Boolean = false
    @Volatile
    var onPlayResumed: (() -> Unit)? = null

    fun syncFromPrefs(prefs: AppPrefs) {
        freezeDurationMs.set(prefs.teleportDurationMs)
        fakeLagMs.set(prefs.fakeLagMsPref)
        packetLossPercent.set(prefs.fakeLagLossPref)
        direction.set(prefs.netDirectionPref)
    }

    fun updateTelemetry(transform: (LiveTelemetry) -> LiveTelemetry) {
        _telemetry.value = transform(_telemetry.value)
    }

    fun setPlay(resetHeld: Boolean = true) {
        actionMode.set(NetActionMode.PLAY)
        actionExpiresAtMs.set(0L)
        lagEpoch.incrementAndGet()
        if (resetHeld) {
            heldPacketsCount.set(0L)
        }
        onPlayResumed?.invoke()
        updateTelemetry {
            it.copy(
                netAction = NetActionMode.PLAY,
                remainingCountdownMs = 0L,
                heldPackets = heldPacketsCount.get()
            )
        }
    }

    fun triggerFreeze(durationMs: Long) {
        actionMode.set(NetActionMode.FREEZE)
        val expires = if (durationMs <= 0L) 0L else System.currentTimeMillis() + durationMs
        actionExpiresAtMs.set(expires)
        updateTelemetry { it.copy(netAction = NetActionMode.FREEZE, remainingCountdownMs = durationMs) }
    }

    fun toggleFakeLag() {
        val current = actionMode.get()
        if (current == NetActionMode.FAKE_LAG) {
            setPlay(resetHeld = true)
            return
        }
        if (current == NetActionMode.TELEPORT) {
            onPlayResumed?.invoke()
        }
        actionMode.set(NetActionMode.FAKE_LAG)
        actionExpiresAtMs.set(0L)
        updateTelemetry {
            it.copy(
                netAction = NetActionMode.FAKE_LAG,
                remainingCountdownMs = 0L,
                heldPackets = heldPacketsCount.get()
            )
        }
    }

    fun toggleTeleport(durationMs: Long) {
        if (actionMode.get() == NetActionMode.TELEPORT) {
            setPlay(resetHeld = true)
            return
        }
        lagEpoch.incrementAndGet()
        triggerTeleport(durationMs)
    }

    fun triggerTeleport(durationMs: Long) {
        val dur = durationMs.coerceAtLeast(0L)
        actionMode.set(NetActionMode.TELEPORT)
        val expires = if (dur <= 0L) 0L else System.currentTimeMillis() + dur
        actionExpiresAtMs.set(expires)
        updateTelemetry { it.copy(netAction = NetActionMode.TELEPORT, remainingCountdownMs = dur) }
    }

    fun checkTimerExpiry(): NetActionMode {
        val mode = actionMode.get()
        val exp = actionExpiresAtMs.get()
        if ((mode == NetActionMode.FREEZE || mode == NetActionMode.TELEPORT) && exp > 0L) {
            val left = exp - System.currentTimeMillis()
            if (left <= 0L) {
                setPlay(resetHeld = false)
                return NetActionMode.PLAY
            }
        }
        return mode
    }

    fun remainingMs(): Long {
        val exp = actionExpiresAtMs.get()
        if (exp <= 0L) return 0L
        return (exp - System.currentTimeMillis()).coerceAtLeast(0L)
    }
}
