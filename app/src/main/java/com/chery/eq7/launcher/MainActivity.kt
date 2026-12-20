package com.chery.eq7.launcher

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.chery.eq7.launcher.cam.SideCameraController
import com.chery.eq7.launcher.data.SettingsStore
import com.chery.eq7.launcher.data.VehicleDataRepository
import com.chery.eq7.launcher.data.VhalScanner
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.CenterTab
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.DriveModeTheme
import com.chery.eq7.launcher.model.GaugeStyle
import com.chery.eq7.launcher.model.GearState
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.TurnSignal
import com.chery.eq7.launcher.model.UiScale
import com.chery.eq7.launcher.model.VehicleSnapshot
import com.chery.eq7.launcher.nav.NavEmbedManager
import com.chery.eq7.launcher.ui.BrandAssetsHelper
import com.chery.eq7.launcher.ui.GaugeView
import com.chery.eq7.launcher.ui.Strings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsStore
    private lateinit var repo: VehicleDataRepository
    private lateinit var navEmbed: NavEmbedManager
    private lateinit var camController: SideCameraController

    private var activeTab: CenterTab = CenterTab.SETTINGS
    private var snapshot = VehicleSnapshot()
    private val clockHandler = Handler(Looper.getMainLooper())
    private var lastTpmsKey: String = ""

    // Top-level views
    private lateinit var rootFrame: FrameLayout
    private lateinit var rootCol: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var brandContainer: FrameLayout
    private lateinit var statusTv: TextView
    private lateinit var dockBar: LinearLayout
    private lateinit var leftTitleTv: TextView
    private lateinit var leftHintTv: TextView
    private lateinit var rightTitleTv: TextView
    private lateinit var leftCard: LinearLayout
    private lateinit var centerCard: LinearLayout
    private lateinit var rightCard: LinearLayout
    private lateinit var centerContent: FrameLayout
    private lateinit var gearRow: LinearLayout

    private lateinit var leftGauge: GaugeView
    private lateinit var rightGauge: GaugeView
    private lateinit var leftCamContainer: FrameLayout
    private lateinit var rightCamContainer: FrameLayout
    private lateinit var leftCamView: TextureView
    private lateinit var rightCamView: TextureView
    private lateinit var leftCamStatus: TextView
    private lateinit var rightCamStatus: TextView
    private var sleepOverlay: FrameLayout? = null
    private var currentTurnRendered: TurnSignal = TurnSignal.NONE

    private val dockButtons = mutableMapOf<CenterTab, TextView>()
    private val gearViews = mutableMapOf<GearState, TextView>()

    private val clockTicker = object : Runnable {
        override fun run() {
            updateTopStatus()
            if (settings.leftWidget == LeftWidget.CLOCK) {
                renderLeftWidget()
            }
            clockHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        settings = SettingsStore(this)
        navEmbed = NavEmbedManager(this)
        camController = SideCameraController(this) { msg ->
            runOnUiThread {
                leftCamStatus.text = msg
                rightCamStatus.text = msg
            }
        }

        buildCockpitUi()
        setContentView(rootFrame)

        repo = VehicleDataRepository(this, settings) { snap ->
            snapshot = snap
            applyTelemetry()
        }

        requestNeededPermissions()
        applyThemeAndLabels()
        renderCenterTab()
        renderLeftWidget()
        applyTelemetry()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        repo.start()
        clockHandler.post(clockTicker)
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockTicker)
        repo.stop()
        camController.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        navEmbed.releaseActivityView()
    }

    // Home launcher should never exit on Back press
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (activeTab != CenterTab.SETTINGS && activeTab != CenterTab.NAV) {
            activeTab = CenterTab.NAV
            renderCenterTab()
            applyThemeAndLabels()
        }
    }

    private fun hideSystemBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) perms.add(Manifest.permission.CAMERA)
        if (perms.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        repo.refreshPermissions()
    }

    // -----------------------------------------------------------------------
    // UI Construction (Strictly Locked LTR Structural Layout for 1920x720)
    // -----------------------------------------------------------------------
    private fun buildCockpitUi() {
        rootFrame = FrameLayout(this)
        rootFrame.layoutDirection = View.LAYOUT_DIRECTION_LTR

        rootCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }

        // Top Bar
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(6))
        }
        brandContainer = FrameLayout(this)
        statusTv = TextView(this).apply {
            textSize = 14f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        topBar.addView(brandContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        topBar.addView(statusTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(12)
        })
        rootCol.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)))

        // Main 3-column body (31% Left | 38% Center | 31% Right)
        val bodyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        // LEFT CARD (Pedal / Charge / Clock / Compass — clickable to cycle)
        leftCard = createPanelCard().apply {
            setOnClickListener {
                val vals = LeftWidget.values()
                val next = vals[(vals.indexOf(settings.leftWidget) + 1) % vals.size]
                settings.leftWidget = next
                renderLeftWidget()
                applyTelemetry()
            }
        }
        leftTitleTv = makeColumnHeader()
        leftCard.addView(leftTitleTv)

        val leftStack = FrameLayout(this)
        leftGauge = GaugeView(this)
        leftCamView = TextureView(this)
        leftCamStatus = makeCamOverlayText()
        leftCamContainer = makeCircularCameraHost(leftCamView, leftCamStatus)
        leftStack.addView(leftGauge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        leftStack.addView(leftCamContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        leftCard.addView(leftStack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        leftHintTv = TextView(this).apply {
            text = "PEDAL • CHARGE • CLOCK • COMPASS"
            textSize = 10f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6B8098"))
        }
        leftCard.addView(leftHintTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22)))

        // CENTER CARD (Multi-functional Panel)
        centerCard = createPanelCard()
        centerContent = FrameLayout(this)
        centerCard.addView(centerContent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // RIGHT CARD (Speed + [P R N D])
        rightCard = createPanelCard()
        rightTitleTv = makeColumnHeader()
        rightCard.addView(rightTitleTv)

        val rightStack = FrameLayout(this)
        rightGauge = GaugeView(this).apply {
            kind = GaugeView.Kind.SPEED
            maxValue = 180f
        }
        rightCamView = TextureView(this)
        rightCamStatus = makeCamOverlayText()
        rightCamContainer = makeCircularCameraHost(rightCamView, rightCamStatus)
        rightStack.addView(rightGauge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rightStack.addView(rightCamContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rightCard.addView(rightStack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        gearRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for (g in listOf(GearState.P, GearState.R, GearState.N, GearState.D)) {
            val tv = TextView(this).apply {
                text = g.name
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(2), dp(12), dp(2))
            }
            gearViews[g] = tv
            gearRow.addView(tv)
        }
        rightCard.addView(gearRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))

        bodyRow.addView(leftCard, sideCardParams(0.31f))
        bodyRow.addView(centerCard, sideCardParams(0.38f))
        bodyRow.addView(rightCard, sideCardParams(0.31f))
        rootCol.addView(bodyRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom 9-Tab Dock
        dockBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(6))
        }
        for (tab in CenterTab.values()) {
            val btn = TextView(this).apply {
                textSize = 12f
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener {
                    activeTab = tab
                    if (tab == CenterTab.SLEEP) showSleepOverlay() else {
                        renderCenterTab()
                        applyThemeAndLabels()
                    }
                }
            }
            dockButtons[tab] = btn
            dockBar.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        rootCol.addView(dockBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))

        rootFrame.addView(rootCol, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun sideCardParams(weight: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(dp(6), 0, dp(6), 0)
        }

    private fun createPanelCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(8))
    }

    private fun makeColumnHeader(): TextView = TextView(this).apply {
        textSize = 15f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        letterSpacing = 0.08f
    }

    private fun makeCamOverlayText(): TextView = TextView(this).apply {
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.argb(135, 5, 8, 13))
        setPadding(dp(8), dp(4), dp(8), dp(4))
    }

    private fun makeCircularCameraHost(tv: TextureView, status: TextView): FrameLayout {
        val frame = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#05080D"))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val s = minOf(view.width, view.height)
                    val left = (view.width - s) / 2
                    val top = (view.height - s) / 2
                    outline.setOval(left, top, left + s, top + s)
                }
            }
            clipToOutline = true
        }
        frame.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(
            status,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
        return frame
    }

    private fun cardBgDrawable(fill: Int, border: Int, radiusDp: Float = 14f): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), border)
        }

    private fun applyThemeAndLabels() {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val s = settings.uiScale

        rootFrame.setBackgroundColor(pal.bg)
        topBar.setBackgroundColor(pal.panelBg)
        dockBar.setBackgroundColor(pal.panelBg)

        // Adaptive Top Bar with Chery Emblem
        topBar.layoutParams = (topBar.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((42f * s.barHeightScale).toInt())
        }
        topBar.setPadding(dp(20), sdp(5), dp(20), sdp(5))
        brandContainer.removeAllViews()
        brandContainer.addView(BrandAssetsHelper.createTopBarBrand(this, pal, s))

        statusTv.setTextColor(pal.textSecondary)
        val maxStatusSp = (14f * s.textScale).toInt().coerceIn(11, 19)
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            statusTv, 9, maxStatusSp, 1, TypedValue.COMPLEX_UNIT_SP
        )

        leftCard.background = cardBgDrawable(pal.panelBg, pal.cardBorder)
        centerCard.background = cardBgDrawable(pal.panelBg, pal.cardBorder)
        rightCard.background = cardBgDrawable(pal.panelBg, pal.cardBorder)

        leftTitleTv.setTextColor(pal.textPrimary)
        leftTitleTv.textSize = (15f * s.textScale).coerceAtMost(21f)
        rightTitleTv.setTextColor(pal.textPrimary)
        rightTitleTv.textSize = (15f * s.textScale).coerceAtMost(21f)
        rightTitleTv.text = Strings.speedTitle(lang)
        leftTitleTv.text = Strings.leftWidgetName(lang, settings.leftWidget)

        leftHintTv.textSize = (10f * s.textScale).coerceAtMost(13.5f)
        leftHintTv.layoutParams = (leftHintTv.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((22f * s.barHeightScale).toInt())
        }

        gearRow.layoutParams = (gearRow.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((28f * s.barHeightScale).toInt())
        }
        for ((_, tv) in gearViews) {
            tv.textSize = (16f * s.textScale).coerceAtMost(22f)
            tv.setPadding(sdp(10), sdp(2), sdp(10), sdp(2))
        }

        leftCamStatus.textSize = (12f * s.textScale).coerceAtMost(17f)
        rightCamStatus.textSize = (12f * s.textScale).coerceAtMost(17f)

        // Adaptive Bottom 9-Tab Dock
        dockBar.layoutParams = (dockBar.layoutParams as LinearLayout.LayoutParams).apply {
            height = dp((48f * s.barHeightScale).toInt())
        }
        val dockPadH = if (s.ordinal >= UiScale.XLARGE.ordinal) dp(2) else dp(4)
        val maxDockSp = (12f * s.textScale).toInt().coerceIn(10, 17)
        for ((tab, btn) in dockButtons) {
            btn.text = Strings.tabLabel(lang, tab)
            btn.setPadding(dockPadH, sdp(5), dockPadH, sdp(5))
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                btn, 9, maxDockSp, 1, TypedValue.COMPLEX_UNIT_SP
            )
            val isActive = tab == activeTab
            btn.setTextColor(if (isActive) pal.modeAccent else pal.textSecondary)
            btn.background = if (isActive) {
                cardBgDrawable(
                    Color.argb(32, Color.red(pal.modeAccent), Color.green(pal.modeAccent), Color.blue(pal.modeAccent)),
                    pal.modeAccent,
                    10f
                )
            } else null
            btn.requestLayout()
        }

        leftGauge.appTheme = settings.appTheme
        leftGauge.driveMode = settings.driveMode
        leftGauge.gaugeStyle = settings.gaugeStyle
        leftGauge.uiScale = s
        leftGauge.regenLabel = Strings.regen(lang)
        leftGauge.noDataLabel = Strings.noData(lang)

        rightGauge.appTheme = settings.appTheme
        rightGauge.driveMode = settings.driveMode
        rightGauge.gaugeStyle = settings.gaugeStyle
        rightGauge.uiScale = s
        rightGauge.noDataLabel = Strings.noData(lang)
        rightGauge.alertThreshold = settings.speedAlertThreshold.toFloat()

        topBar.requestLayout()
        dockBar.requestLayout()
        leftGauge.invalidate()
        rightGauge.invalidate()
        updateTopStatus()
    }

    private fun updateTopStatus() {
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val temp = snapshot.outsideTempC?.let { String.format(Locale.US, "%.0f°C", it) } ?: "--°C"
        val gpsTxt = if (snapshot.gpsLocked) "GPS OK" else "GPS --"
        val vhalTxt = if (snapshot.vhalConnected) "VHAL OK" else "VHAL --"
        val bat = snapshot.batteryPercent?.let { "${it.toInt()}%" } ?: "--%"
        statusTv.text = "$time   $temp   ${snapshot.networkLabel}   $gpsTxt   $vhalTxt   $bat"
    }

    private fun renderLeftWidget() {
        val lang = settings.language
        leftTitleTv.text = Strings.leftWidgetName(lang, settings.leftWidget)
        when (settings.leftWidget) {
            LeftWidget.PEDAL -> {
                leftGauge.kind = GaugeView.Kind.PEDAL
                leftGauge.maxValue = 100f
                leftGauge.unitLabel = "kW"
            }
            LeftWidget.CHARGE -> {
                leftGauge.kind = GaugeView.Kind.CHARGE
                leftGauge.maxValue = 100f
                leftGauge.unitLabel = "km"
            }
            LeftWidget.CLOCK -> {
                leftGauge.kind = GaugeView.Kind.COMPASS
                val now = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                leftGauge.value = null
                leftGauge.noDataLabel = now
                leftGauge.subtitle = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            }
            LeftWidget.COMPASS -> {
                leftGauge.kind = GaugeView.Kind.COMPASS
                leftGauge.maxValue = 360f
                leftGauge.noDataLabel = Strings.noData(lang)
            }
        }
        leftGauge.invalidate()
    }

    private fun applyTelemetry() {
        val lang = settings.language
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)

        // Speed Gauge (Right)
        val spd = snapshot.speedKmh
        rightGauge.value = spd
        rightGauge.unitLabel = if (spd == null) Strings.noData(lang) else "km/h (${snapshot.speedSource})"
        rightGauge.alertThreshold = settings.speedAlertThreshold.toFloat()
        val spdAlert = settings.speedAlertEnabled && spd != null && spd > settings.speedAlertThreshold
        rightGauge.alertActive = spdAlert
        rightGauge.alertPillText = if (spdAlert) Strings.speedLimit(lang, settings.speedAlertThreshold) else null
        rightGauge.invalidate()

        // Gear Bar
        for ((g, tv) in gearViews) {
            val selected = snapshot.gear == g
            tv.setTextColor(if (selected) pal.modeAccent else pal.textSecondary)
            tv.background = if (selected) cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f) else null
        }

        // Left Gauge according to selected widget
        when (settings.leftWidget) {
            LeftWidget.PEDAL -> {
                val kw = snapshot.powerKw
                val regen = kw != null && kw < -0.5f
                val absKw = kw?.let { abs(it) }
                leftGauge.value = snapshot.pedalPercent ?: absKw?.let { ((it / settings.maxMotorPowerKw) * 100f).coerceIn(0f, 100f) }
                leftGauge.regenActive = regen
                leftGauge.subtitle = if (kw == null) Strings.noData(lang) else String.format(Locale.US, "%.1f kW", kw)
                val pwrAlert = settings.pedalAlertEnabled && kw != null && kw >= settings.pedalAlertKw
                leftGauge.alertActive = pwrAlert
                leftGauge.alertPillText = if (pwrAlert) Strings.powerLimit(lang, settings.pedalAlertKw) else null
            }
            LeftWidget.CHARGE -> {
                leftGauge.value = snapshot.batteryPercent
                leftGauge.regenActive = false
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                leftGauge.subtitle = snapshot.rangeKm?.let { "${it.toInt()} km" } ?: Strings.noData(lang)
            }
            LeftWidget.CLOCK -> {
                leftGauge.value = null
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                leftGauge.noDataLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            }
            LeftWidget.COMPASS -> {
                leftGauge.value = snapshot.bearingDeg
                leftGauge.alertActive = false
                leftGauge.alertPillText = null
                leftGauge.subtitle = if (snapshot.bearingDeg != null) "GPS" else Strings.noData(lang)
            }
        }
        leftGauge.invalidate()

        // Circular Turn-Signal Side Cameras (real Camera2 feed only)
        if (snapshot.turnSignal != currentTurnRendered) {
            currentTurnRendered = snapshot.turnSignal
            when (snapshot.turnSignal) {
                TurnSignal.LEFT -> {
                    leftGauge.visibility = View.GONE
                    leftCamContainer.visibility = View.VISIBLE
                    rightCamContainer.visibility = View.GONE
                    rightGauge.visibility = View.VISIBLE
                    camController.startPreview(leftCamView, settings.cameraId)
                }
                TurnSignal.RIGHT -> {
                    rightGauge.visibility = View.GONE
                    rightCamContainer.visibility = View.VISIBLE
                    leftCamContainer.visibility = View.GONE
                    leftGauge.visibility = View.VISIBLE
                    camController.startPreview(rightCamView, settings.cameraId)
                }
                TurnSignal.NONE -> {
                    camController.stop()
                    leftCamContainer.visibility = View.GONE
                    rightCamContainer.visibility = View.GONE
                    leftGauge.visibility = View.VISIBLE
                    rightGauge.visibility = View.VISIBLE
                }
            }
        }

        // Refresh TPMS live badges only when real tire pressure values change
        if (activeTab == CenterTab.TPMS) {
            val key = "${snapshot.tireFlKpa}|${snapshot.tireFrKpa}|${snapshot.tireRlKpa}|${snapshot.tireRrKpa}"
            if (key != lastTpmsKey) {
                renderCenterTab()
            }
        }

        updateTopStatus()
    }

    // -----------------------------------------------------------------------
    // Center Panel Views
    // -----------------------------------------------------------------------
    private fun renderCenterTab() {
        centerContent.removeAllViews()
        val view: View = when (activeTab) {
            CenterTab.SETTINGS -> buildSettingsView()
            CenterTab.NAV -> buildNavView()
            CenterTab.CAM -> buildCameraView()
            CenterTab.TRIP -> buildTelemetrySummaryView(isTrip = true)
            CenterTab.TPMS -> buildTelemetrySummaryView(isTrip = false)
            CenterTab.ALERTS -> buildDiagnosticsView()
            CenterTab.MUSIC -> buildMusicControlView()
            CenterTab.PHOTOS -> buildSimpleInfoView(
                Strings.photosTitle(settings.language),
                Strings.photosSubtitle(settings.language)
            )
            CenterTab.SLEEP -> View(this)
        }
        centerContent.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun buildSettingsView(): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(sdp(8), sdp(4), sdp(8), sdp(10))
        }
        col.addView(TextView(this).apply {
            text = Strings.settingsHeader(lang)
            textSize = sp(18f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            gravity = Gravity.CENTER
            setPadding(0, sdp(2), 0, sdp(8))
        })

        // 1. Language Row
        col.addView(makeToggleRow(
            Strings.langLabel(lang),
            "العربية" to (lang == Language.AR),
            "English" to (lang == Language.EN)
        ) { pickFirst ->
            settings.language = if (pickFirst) Language.AR else Language.EN
            applyThemeAndLabels()
            renderLeftWidget()
            renderCenterTab()
        })

        // 2. Theme Row
        col.addView(makeToggleRow(
            Strings.themeLabel(lang),
            Strings.night(lang) to (settings.appTheme == AppTheme.NIGHT),
            Strings.day(lang) to (settings.appTheme == AppTheme.DAY)
        ) { pickFirst ->
            settings.appTheme = if (pickFirst) AppTheme.NIGHT else AppTheme.DAY
            applyThemeAndLabels()
            renderCenterTab()
        })

        // 3. Gauge Mode Row
        col.addView(makeToggleRow(
            Strings.gaugeModeLabel(lang),
            Strings.digital(lang) to (settings.gaugeStyle == GaugeStyle.DIGITAL),
            Strings.numeric(lang) to (settings.gaugeStyle == GaugeStyle.NUMERIC)
        ) { pickFirst ->
            settings.gaugeStyle = if (pickFirst) GaugeStyle.DIGITAL else GaugeStyle.NUMERIC
            applyThemeAndLabels()
            renderCenterTab()
        })

        // 4. Text & Icon Size Row (NORMAL / LARGE / XLARGE / LARGEST)
        col.addView(makeFourOptionRow(
            title = Strings.uiScaleLabel(lang),
            items = UiScale.values().toList(),
            selected = settings.uiScale,
            labelOf = { Strings.uiScaleOptionLabel(lang, it) },
            accentOf = { pal.modeAccent },
            onSelect = { newScale ->
                settings.uiScale = newScale
                applyThemeAndLabels()
                renderLeftWidget()
                renderCenterTab()
            }
        ))

        // 5. Drive Mode Row (responsive 4 pills or 2x2 grid)
        col.addView(makeFourOptionRow(
            title = Strings.driveModeLabelTitle(lang),
            items = DriveMode.values().toList(),
            selected = settings.driveMode,
            labelOf = { Strings.driveModeLabel(lang, it) },
            accentOf = { DriveModeTheme.accentFor(it) },
            onSelect = { mode ->
                settings.driveMode = mode
                applyThemeAndLabels()
                renderCenterTab()
            }
        ))

        // 6. Speed Alert Row
        col.addView(makeStepperAlertRow(
            Strings.speedAlertLabel(lang),
            "${settings.speedAlertThreshold} km/h",
            settings.speedAlertEnabled,
            onMinus = {
                settings.speedAlertThreshold -= 5
                applyTelemetry()
                renderCenterTab()
            },
            onPlus = {
                settings.speedAlertThreshold += 5
                applyTelemetry()
                renderCenterTab()
            },
            onToggle = {
                settings.speedAlertEnabled = !settings.speedAlertEnabled
                applyTelemetry()
                renderCenterTab()
            }
        ))

        // 7. Pedal Alert Row
        col.addView(makeStepperAlertRow(
            Strings.pedalAlertLabel(lang),
            "${settings.pedalAlertKw} kW",
            settings.pedalAlertEnabled,
            onMinus = {
                settings.pedalAlertKw -= 5
                applyTelemetry()
                renderCenterTab()
            },
            onPlus = {
                settings.pedalAlertKw += 5
                applyTelemetry()
                renderCenterTab()
            },
            onToggle = {
                settings.pedalAlertEnabled = !settings.pedalAlertEnabled
                applyTelemetry()
                renderCenterTab()
            }
        ))

        // 8. Embedded Navigation App Picker (fresh LayoutParams)
        val navRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
        }
        val currentNavName = navEmbed.resolveLabel(settings.navPackage) ?: Strings.chooseApp(lang)
        val navTitleTv = TextView(this).apply {
            text = Strings.navAppLabel(lang)
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }
        val navBtnTv = TextView(this).apply {
            text = currentNavName
            textSize = sp(12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.modeAccent)
            setPadding(sdp(12), sdp(6), sdp(12), sdp(6))
            background = cardBgDrawable(Color.TRANSPARENT, pal.modeAccent, 8f)
            setOnClickListener { showNavAppPicker() }
        }
        if (settings.uiScale == UiScale.LARGEST) {
            navRow.addView(navTitleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            navRow.addView(navBtnTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            navRow.addView(navTitleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            navRow.addView(navBtnTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        col.addView(navRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(0, 0, 0, sdp(6))
        })

        scroll.addView(col)
        return scroll
    }

    private fun <T> makeFourOptionRow(
        title: String,
        items: List<T>,
        selected: T,
        labelOf: (T) -> String,
        accentOf: (T) -> Int,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val useTwoByTwo = settings.uiScale.ordinal >= UiScale.XLARGE.ordinal
        val pillHeightPx = dp((32f * settings.uiScale.barHeightScale).toInt())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(0, 0, 0, sdp(6))
        })

        fun makePill(item: T): TextView {
            val active = item == selected
            val accent = accentOf(item)
            return TextView(this).apply {
                text = labelOf(item)
                maxLines = 1
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(sdp(6), sdp(2), sdp(6), sdp(2))
                val maxSp = (11.5f * settings.uiScale.textScale).toInt().coerceIn(10, 17)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 9, maxSp, 1, TypedValue.COMPLEX_UNIT_SP
                )
                setTextColor(if (active) Color.BLACK else pal.textSecondary)
                background = cardBgDrawable(
                    if (active) accent else Color.TRANSPARENT,
                    if (active) accent else pal.cardBorder,
                    8f
                )
                setOnClickListener { onSelect(item) }
            }
        }

        if (useTwoByTwo) {
            val rows = items.chunked(2)
            for ((rIdx, chunk) in rows.withIndex()) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                }
                for ((iIdx, item) in chunk.withIndex()) {
                    r.addView(makePill(item), LinearLayout.LayoutParams(0, pillHeightPx, 1f).apply {
                        if (iIdx > 0) marginStart = sdp(6)
                    })
                }
                card.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (rIdx > 0) topMargin = sdp(6)
                })
            }
        } else {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for ((idx, item) in items.withIndex()) {
                r.addView(makePill(item), LinearLayout.LayoutParams(0, pillHeightPx, 1f).apply {
                    if (idx > 0) marginStart = sdp(5)
                })
            }
            card.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return card
    }

    private fun makeToggleRow(
        title: String,
        leftOpt: Pair<String, Boolean>,
        rightOpt: Pair<String, Boolean>,
        onPick: (Boolean) -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val stackVertical = settings.uiScale == UiScale.LARGEST
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }

        fun pill(label: String, selected: Boolean, isFirst: Boolean): TextView = TextView(this).apply {
            text = label
            textSize = sp(12f)
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(sdp(14), sdp(6), sdp(14), sdp(6))
            setTextColor(if (selected) Color.BLACK else pal.textSecondary)
            background = cardBgDrawable(
                if (selected) pal.modeAccent else Color.TRANSPARENT,
                if (selected) pal.modeAccent else pal.cardBorder,
                8f
            )
            setOnClickListener { onPick(isFirst) }
        }

        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            pills.addView(pill(leftOpt.first, leftOpt.second, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pills.addView(pill(rightOpt.first, rightOpt.second, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = sdp(6)
            })
            row.addView(pills, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pills.addView(pill(leftOpt.first, leftOpt.second, true))
            pills.addView(pill(rightOpt.first, rightOpt.second, false), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = sdp(6)
            })
            row.addView(pills)
        }
        return row
    }

    private fun makeStepperAlertRow(
        title: String,
        valueText: String,
        enabled: Boolean,
        onMinus: () -> Unit,
        onPlus: () -> Unit,
        onToggle: () -> Unit
    ): LinearLayout {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val stackVertical = settings.uiScale.ordinal >= UiScale.XLARGE.ordinal
        val row = LinearLayout(this).apply {
            orientation = if (stackVertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
            setPadding(sdp(10), sdp(7), sdp(10), sdp(7))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, sdp(6))
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
        }

        fun stepBtn(sym: String, action: () -> Unit) = TextView(this).apply {
            text = sym
            textSize = sp(15f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(pal.textPrimary)
            background = cardBgDrawable(Color.TRANSPARENT, pal.cardBorder, 8f)
            setPadding(sdp(12), sdp(4), sdp(12), sdp(4))
            setOnClickListener { action() }
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(stepBtn("-") { onMinus() })
        controls.addView(TextView(this).apply {
            text = valueText
            textSize = sp(13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            setPadding(sdp(10), 0, sdp(10), 0)
        })
        controls.addView(stepBtn("+") { onPlus() })
        controls.addView(TextView(this).apply {
            text = if (enabled) Strings.on(lang) else Strings.off(lang)
            textSize = sp(11f)
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (enabled) Color.BLACK else pal.textSecondary)
            background = cardBgDrawable(
                if (enabled) pal.modeAccent else Color.TRANSPARENT,
                if (enabled) pal.modeAccent else pal.cardBorder,
                8f
            )
            setPadding(sdp(10), sdp(5), sdp(10), sdp(5))
            setOnClickListener { onToggle() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = sdp(8)
        })

        if (stackVertical) {
            row.addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = sdp(6)
            })
            row.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        } else {
            row.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(controls)
        }
        return row
    }

    private fun buildNavView(): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val container = FrameLayout(this)
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(10))
        }
        val pkg = settings.navPackage
        val selectedLabel = navEmbed.resolveLabel(pkg)

        col.addView(
            BrandAssetsHelper.createBackdropHeaderCard(
                this,
                pal,
                R.drawable.nav_3d_bg,
                Strings.navTitle(lang),
                selectedLabel ?: pkg,
                settings.uiScale,
                104
            )
        )

        val infoTv = TextView(this).apply {
            text = if (selectedLabel != null) "$selectedLabel ($pkg)" else Strings.navNotSelected(lang)
            textSize = sp(12.5f)
            setTextColor(pal.textSecondary)
            gravity = Gravity.CENTER
            setPadding(sdp(4), sdp(6), sdp(4), sdp(10))
        }
        col.addView(infoTv)

        val statusOut = TextView(this).apply {
            textSize = sp(11f)
            setTextColor(pal.modeAccent)
            gravity = Gravity.CENTER
            setPadding(0, sdp(6), 0, sdp(6))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow.addView(Button(this).apply {
            text = Strings.chooseApp(lang)
            textSize = sp(12f).coerceAtMost(16f)
            setOnClickListener { showNavAppPicker() }
        })
        if (pkg != null) {
            btnRow.addView(Button(this).apply {
                text = Strings.navEmbedBtn(lang)
                textSize = sp(12f).coerceAtMost(16f)
                setOnClickListener {
                    statusOut.text = navEmbed.embedOrLaunch(pkg, container)
                }
            })
        }
        col.addView(btnRow)
        col.addView(statusOut)
        col.addView(TextView(this).apply {
            text = Strings.navAdbHint(lang)
            textSize = sp(10f)
            typeface = Typeface.MONOSPACE
            setTextColor(pal.textSecondary)
            setPadding(sdp(8), sdp(8), sdp(8), sdp(4))
        })
        scroll.addView(col)
        container.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return container
    }

    private fun showNavAppPicker() {
        val all = navEmbed.listAllLaunchableApps()
        if (all.isEmpty()) {
            Toast.makeText(this, "No launchable apps found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = all.map {
            val tag = if (it.isKnownNav) "[NAV] " else ""
            "$tag${it.label}  (${it.packageName})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(Strings.navAppLabel(settings.language))
            .setItems(labels) { _, which ->
                settings.navPackage = all[which].packageName
                renderCenterTab()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun buildCameraView(): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(10), sdp(10), sdp(10))
        }
        val tv = TextureView(this)
        val status = TextView(this).apply {
            text = Strings.cameraNoSignal(lang)
            textSize = sp(12f)
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setPadding(0, sdp(6), 0, sdp(6))
        }
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        col.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(status)
        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow.addView(Button(this).apply {
            text = "Open Feed"
            textSize = sp(12f).coerceAtMost(16f)
            setOnClickListener {
                camController.startPreview(tv, settings.cameraId)
                status.text = "Cameras: ${camController.listCameraIds()} | V4L2: ${camController.probeV4l2Nodes()}"
            }
        })
        btnRow.addView(Button(this).apply {
            text = Strings.grantCamPerm(lang)
            textSize = sp(12f).coerceAtMost(16f)
            setOnClickListener { requestNeededPermissions() }
        })
        col.addView(btnRow)
        return col
    }

    private fun buildTelemetrySummaryView(isTrip: Boolean): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language

        if (!isTrip) {
            lastTpmsKey = "${snapshot.tireFlKpa}|${snapshot.tireFrKpa}|${snapshot.tireRlKpa}|${snapshot.tireRrKpa}"
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(sdp(10), sdp(6), sdp(10), sdp(8))
            }
            col.addView(TextView(this).apply {
                text = Strings.tpmsTitle(lang)
                textSize = sp(16f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(pal.textPrimary)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, sdp(8))
            })
            col.addView(
                BrandAssetsHelper.buildTpmsCarView(this, pal, settings.appTheme, snapshot, settings.uiScale),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            )
            return col
        }

        val body = listOf(
            "VHAL" to if (snapshot.vhalConnected) "CONNECTED" else "DISCONNECTED",
            "Speed (${snapshot.speedSource})" to (snapshot.speedKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "--"),
            "Power" to (snapshot.powerKw?.let { String.format(Locale.US, "%.2f kW", it) } ?: "--"),
            "Battery" to (snapshot.batteryPercent?.let { String.format(Locale.US, "%.1f %%", it) } ?: "--"),
            "Range" to (snapshot.rangeKm?.let { String.format(Locale.US, "%.0f km", it) } ?: "--"),
            "Outside Temp" to (snapshot.outsideTempC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "--")
        )
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(10))
        }
        col.addView(
            BrandAssetsHelper.createBackdropHeaderCard(
                this,
                pal,
                R.drawable.car_trip_energy,
                Strings.tripTitle(lang),
                snapshot.batteryPercent?.let { "${it.toInt()}% • ${snapshot.rangeKm?.toInt() ?: "--"} km" },
                settings.uiScale,
                100
            )
        )
        for ((k, v) in body) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = cardBgDrawable(pal.cardBg, pal.cardBorder, 10f)
                setPadding(sdp(14), sdp(9), sdp(14), sdp(9))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, sdp(6))
                }
            }
            r.addView(TextView(this).apply {
                text = k
                textSize = sp(13.5f)
                setTextColor(pal.textSecondary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(TextView(this).apply {
                text = v
                textSize = sp(13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(pal.textPrimary)
            })
            col.addView(r)
        }
        scroll.addView(col)
        return scroll
    }

    private fun buildDiagnosticsView(): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val lang = settings.language
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sdp(10), sdp(8), sdp(10), sdp(8))
        }
        if (settings.uiScale != UiScale.LARGEST) {
            col.addView(
                BrandAssetsHelper.createBackdropHeaderCard(
                    this,
                    pal,
                    R.drawable.car_diagnostics_xray,
                    Strings.diagTitle(lang),
                    snapshot.rawStatusMessage,
                    settings.uiScale,
                    82
                )
            )
        }
        val dumpTv = TextView(this).apply {
            text = snapshot.rawStatusMessage
            textSize = sp(10f)
            typeface = Typeface.MONOSPACE
            setTextColor(pal.textPrimary)
            setPadding(sdp(8), sdp(8), sdp(8), sdp(8))
        }
        val btnRow = LinearLayout(this).apply {
            orientation = if (settings.uiScale == UiScale.LARGEST) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnRow.addView(Button(this).apply {
            text = Strings.scanVhal(lang)
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener {
                dumpTv.text = VhalScanner.scanAllProperties(repo.carApi)
            }
        })
        btnRow.addView(Button(this).apply {
            text = Strings.saveVhal(lang)
            textSize = sp(11.5f).coerceAtMost(15f)
            setOnClickListener {
                val path = VhalScanner.exportToFile(this@MainActivity, dumpTv.text.toString())
                Toast.makeText(this@MainActivity, path, Toast.LENGTH_LONG).show()
            }
        })
        col.addView(btnRow)
        val sv = ScrollView(this).apply {
            background = cardBgDrawable(pal.cardBg, pal.cardBorder, 8f)
            addView(dumpTv)
        }
        col.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return col
    }

    private fun buildMusicControlView(): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(sdp(16), sdp(16), sdp(16), sdp(16))
        }
        col.addView(TextView(this).apply {
            text = Strings.musicTitle(settings.language)
            textSize = sp(16f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.textPrimary)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, sdp(16))
        })
        val row = LinearLayout(this).apply {
            orientation = if (settings.uiScale.ordinal >= UiScale.XLARGE.ordinal) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun mediaBtn(label: String, keyCode: Int) = Button(this).apply {
            text = label
            textSize = sp(11.5f).coerceAtMost(16f)
            setOnClickListener {
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
        row.addView(mediaBtn("<< PREV", KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        row.addView(mediaBtn("PLAY / PAUSE", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        row.addView(mediaBtn("NEXT >>", KeyEvent.KEYCODE_MEDIA_NEXT))
        col.addView(row)
        return col
    }

    private fun buildSimpleInfoView(title: String, msg: String): View {
        val pal = DriveModeTheme.palette(settings.appTheme, settings.driveMode)
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(sdp(10), sdp(10), sdp(10), sdp(10))
        }
        col.addView(
            BrandAssetsHelper.createBackdropHeaderCard(
                this,
                pal,
                R.drawable.car_hero_eq7,
                title,
                msg,
                settings.uiScale,
                180
            )
        )
        scroll.addView(col)
        return scroll
    }

    private fun showSleepOverlay() {
        if (sleepOverlay != null) return
        val ov = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(TextView(this@MainActivity).apply {
                text = Strings.sleepTitle(settings.language)
                textSize = sp(20f)
                setTextColor(Color.parseColor("#6E8299"))
                gravity = Gravity.CENTER
                setPadding(sdp(24), sdp(16), sdp(24), sdp(16))
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener {
                rootFrame.removeView(this)
                sleepOverlay = null
                activeTab = CenterTab.NAV
                renderCenterTab()
                applyThemeAndLabels()
            }
        }
        sleepOverlay = ov
        rootFrame.addView(ov, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun sp(base: Float): Float = base * settings.uiScale.textScale
    private fun sdp(base: Int): Int = dp((base * settings.uiScale.padScale).toInt())
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
