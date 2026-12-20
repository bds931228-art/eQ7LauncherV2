package com.chery.eq7.launcher.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.TurnSignal
import com.chery.eq7.launcher.model.VehicleSnapshot

/**
 * Single source of truth for real-time vehicle telemetry.
 * Strictly zero simulated/mock values.
 */
class VehicleDataRepository(
    private val context: Context,
    private val settings: SettingsStore,
    private val listener: (VehicleSnapshot) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    var snapshot = VehicleSnapshot()
        private set

    val carApi = CarApiDataSource(context) { update ->
        val pedalPct = update.powerKw?.let { kw ->
            if (kw <= 0f) 0f else ((kw / settings.maxMotorPowerKw.toFloat()) * 100f).coerceIn(0f, 100f)
        }
        snapshot = snapshot.copy(
            vhalConnected = update.vhalConnected,
            rawStatusMessage = update.statusMessage,
            speedKmh = update.speedKmh ?: if (snapshot.speedSource == "GPS") snapshot.speedKmh else null,
            speedSource = if (update.speedKmh != null) "VHAL" else snapshot.speedSource,
            powerKw = update.powerKw ?: snapshot.powerKw,
            pedalPercent = pedalPct ?: snapshot.pedalPercent,
            batteryPercent = update.batteryPercent ?: snapshot.batteryPercent,
            rangeKm = update.rangeKm ?: snapshot.rangeKm,
            gear = update.gear ?: snapshot.gear,
            turnSignal = update.turnSignal ?: snapshot.turnSignal,
            outsideTempC = update.outsideTempC ?: snapshot.outsideTempC,
            tireFlKpa = update.tireFlKpa ?: snapshot.tireFlKpa,
            tireFrKpa = update.tireFrKpa ?: snapshot.tireFrKpa,
            tireRlKpa = update.tireRlKpa ?: snapshot.tireRlKpa,
            tireRrKpa = update.tireRrKpa ?: snapshot.tireRrKpa,
            networkLabel = readNetworkLabel(),
            lastUpdatedMs = System.currentTimeMillis()
        )
        publish()
    }

    private val gps = GpsDataSource(context) { gpsSpeed, bearing, locked ->
        val useGpsSpeed = snapshot.speedSource != "VHAL" && gpsSpeed != null
        snapshot = snapshot.copy(
            speedKmh = if (useGpsSpeed) gpsSpeed else snapshot.speedKmh,
            speedSource = if (useGpsSpeed) "GPS" else snapshot.speedSource,
            bearingDeg = bearing ?: snapshot.bearingDeg,
            gpsLocked = locked,
            networkLabel = readNetworkLabel(),
            lastUpdatedMs = System.currentTimeMillis()
        )
        publish()
    }

    fun start() {
        snapshot = snapshot.copy(networkLabel = readNetworkLabel())
        publish()
        carApi.start()
        gps.start()
    }

    fun stop() {
        carApi.stop()
        gps.stop()
    }

    fun refreshPermissions() {
        gps.start()
    }

    private fun readNetworkLabel(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return "NO NET"
            val caps = cm.getNetworkCapabilities(active) ?: return "NO NET"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/CELL"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
                else -> "NET"
            }
        } catch (_: Throwable) {
            "NO NET"
        }
    }

    private fun publish() {
        mainHandler.post { listener(snapshot) }
    }
}
