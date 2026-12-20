package com.chery.eq7.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.GaugeStyle
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.UiScale

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("chery_eq7_settings", Context.MODE_PRIVATE)

    var language: Language
        get() = runCatching { Language.valueOf(prefs.getString("lang", Language.AR.name)!!) }
            .getOrDefault(Language.AR)
        set(value) = prefs.edit().putString("lang", value.name).apply()

    var gaugeStyle: GaugeStyle
        get() = runCatching { GaugeStyle.valueOf(prefs.getString("gauge_style", GaugeStyle.DIGITAL.name)!!) }
            .getOrDefault(GaugeStyle.DIGITAL)
        set(value) = prefs.edit().putString("gauge_style", value.name).apply()

    var appTheme: AppTheme
        get() = runCatching { AppTheme.valueOf(prefs.getString("theme", AppTheme.NIGHT.name)!!) }
            .getOrDefault(AppTheme.NIGHT)
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var driveMode: DriveMode
        get() = runCatching { DriveMode.valueOf(prefs.getString("drive_mode", DriveMode.NORMAL.name)!!) }
            .getOrDefault(DriveMode.NORMAL)
        set(value) = prefs.edit().putString("drive_mode", value.name).apply()

    var leftWidget: LeftWidget
        get() = runCatching { LeftWidget.valueOf(prefs.getString("left_widget", LeftWidget.PEDAL.name)!!) }
            .getOrDefault(LeftWidget.PEDAL)
        set(value) = prefs.edit().putString("left_widget", value.name).apply()

    var uiScale: UiScale
        get() = runCatching { UiScale.valueOf(prefs.getString("ui_scale", UiScale.NORMAL.name)!!) }
            .getOrDefault(UiScale.NORMAL)
        set(value) = prefs.edit().putString("ui_scale", value.name).apply()

    var speedAlertEnabled: Boolean
        get() = prefs.getBoolean("speed_alert_on", true)
        set(value) = prefs.edit().putBoolean("speed_alert_on", value).apply()

    var speedAlertThreshold: Int
        get() = prefs.getInt("speed_alert_kmh", 120)
        set(value) = prefs.edit().putInt("speed_alert_kmh", value.coerceIn(40, 180)).apply()

    var pedalAlertEnabled: Boolean
        get() = prefs.getBoolean("pedal_alert_on", true)
        set(value) = prefs.edit().putBoolean("pedal_alert_on", value).apply()

    var pedalAlertKw: Int
        get() = prefs.getInt("pedal_alert_kw", 40)
        set(value) = prefs.edit().putInt("pedal_alert_kw", value.coerceIn(10, 160)).apply()

    var navPackage: String?
        get() = prefs.getString("nav_package", null)
        set(value) = prefs.edit().putString("nav_package", value).apply()

    var cameraId: String?
        get() = prefs.getString("camera_id", null)
        set(value) = prefs.edit().putString("camera_id", value).apply()

    // Max power reference for converting real kW into pedal gauge scale (0..100%)
    var maxMotorPowerKw: Int
        get() = prefs.getInt("max_motor_kw", 155)
        set(value) = prefs.edit().putInt("max_motor_kw", value.coerceIn(80, 300)).apply()
}
