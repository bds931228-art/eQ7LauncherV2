package com.chery.eq7.launcher.model

enum class Language { AR, EN }

enum class GaugeStyle { DIGITAL, NUMERIC }

enum class AppTheme { NIGHT, DAY }

enum class DriveMode { ECO, NORMAL, SPORT, ONE_PEDAL }

enum class LeftWidget { PEDAL, CHARGE, CLOCK, COMPASS }

enum class UiScale(
    val textScale: Float,
    val iconScale: Float,
    val padScale: Float,
    val barHeightScale: Float,
    val gaugeTextScale: Float
) {
    NORMAL(1.00f, 1.00f, 1.00f, 1.00f, 1.00f),
    LARGE(1.14f, 1.12f, 1.06f, 1.08f, 1.10f),
    XLARGE(1.28f, 1.24f, 1.12f, 1.16f, 1.18f),
    LARGEST(1.42f, 1.36f, 1.18f, 1.24f, 1.26f)
}

enum class CenterTab {
    NAV, CAM, TRIP, TPMS, ALERTS, MUSIC, PHOTOS, SLEEP, SETTINGS
}

enum class TurnSignal { NONE, LEFT, RIGHT }

enum class GearState { P, R, N, D, UNKNOWN }

/**
 * Strictly nullable real telemetry snapshot.
 * null means NO REAL SENSOR DATA has been received yet — never faked or simulated.
 */
data class VehicleSnapshot(
    val speedKmh: Float? = null,
    val speedSource: String = "NONE",
    val powerKw: Float? = null,          // positive = discharge (pedal), negative = regen
    val pedalPercent: Float? = null,     // 0..100 if provided by vendor VHAL or derived from kW
    val batteryPercent: Float? = null,   // 0..100
    val rangeKm: Float? = null,
    val gear: GearState = GearState.UNKNOWN,
    val turnSignal: TurnSignal = TurnSignal.NONE,
    val outsideTempC: Float? = null,
    val bearingDeg: Float? = null,       // real GPS bearing (degrees 0..360)
    val tireFlKpa: Float? = null,
    val tireFrKpa: Float? = null,
    val tireRlKpa: Float? = null,
    val tireRrKpa: Float? = null,
    val vhalConnected: Boolean = false,
    val gpsLocked: Boolean = false,
    val networkLabel: String = "NO NET",
    val lastUpdatedMs: Long = 0L,
    val rawStatusMessage: String = "Waiting for vehicle service"
)

data class NavAppOption(
    val label: String,
    val packageName: String,
    val isKnownNav: Boolean
)
