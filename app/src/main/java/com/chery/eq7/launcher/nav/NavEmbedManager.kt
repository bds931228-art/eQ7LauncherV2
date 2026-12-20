package com.chery.eq7.launcher.nav

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import com.chery.eq7.launcher.model.NavAppOption
import java.lang.reflect.Method

/**
 * Embeds a REAL installed navigation app (Waze, Organic Maps, OsmAnd, Google Maps,
 * AutoNavi/Amap, or any user-chosen package) inside the center cockpit slot.
 *
 * Android 9 (API 28) strategies:
 * 1) ActivityView (system/priv-app signature only, tried safely via reflection).
 * 2) Freeform window launch bounds positioned over the exact center panel Rect.
 */
class NavEmbedManager(private val activity: Activity) {

    private var activityViewInstance: View? = null

    private val knownPackages = setOf(
        "com.waze",
        "app.organicmaps",
        "net.osmand",
        "net.osmand.plus",
        "com.google.android.apps.maps",
        "com.autonavi.amapauto",
        "com.autonavi.minimap",
        "com.baidu.BaiduMap",
        "ru.yandex.yandexnavi",
        "com.sygic.aura",
        "com.here.app.maps",
        "cz.seznam.mapy"
    )

    fun listInstalledNavCandidates(): List<NavAppOption> {
        val pm = activity.packageManager
        val out = mutableListOf<NavAppOption>()
        val apps = pm.getInstalledApplications(0)
        for (app in apps) {
            val launch = pm.getLaunchIntentForPackage(app.packageName) ?: continue
            if (app.packageName == activity.packageName) continue
            val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName)
            val lowPkg = app.packageName.lowercase()
            val lowLabel = label.lowercase()
            val isKnown = knownPackages.contains(app.packageName) ||
                lowPkg.contains("map") || lowPkg.contains("nav") ||
                lowPkg.contains("waze") || lowPkg.contains("orange") ||
                lowLabel.contains("map") || lowLabel.contains("nav") ||
                lowLabel.contains("waze") || lowLabel.contains("orange")
            if (isKnown) {
                out.add(NavAppOption(label, app.packageName, true))
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    fun listAllLaunchableApps(): List<NavAppOption> {
        val pm = activity.packageManager
        return pm.getInstalledApplications(0)
            .filter { it.packageName != activity.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                val label = runCatching { pm.getApplicationLabel(it).toString() }.getOrDefault(it.packageName)
                NavAppOption(label, it.packageName, knownPackages.contains(it.packageName))
            }
            .sortedWith(compareByDescending<NavAppOption> { it.isKnownNav }.thenBy { it.label.lowercase() })
    }

    fun resolveLabel(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return runCatching {
            val pm = activity.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrNull()
    }

    /**
     * Attempts real embedded launch into [hostContainer].
     * Returns a clear status string describing what actually succeeded on this firmware.
     */
    fun embedOrLaunch(packageName: String, hostContainer: ViewGroup): String {
        val launchIntent = activity.packageManager.getLaunchIntentForPackage(packageName)
            ?: return "App not installed: $packageName"

        // Strategy 1: Try Android 9 hidden ActivityView (works on priv-app/system-signed builds)
        val embedded = tryActivityView(launchIntent, hostContainer)
        if (embedded) return "Embedded via ActivityView: $packageName"

        // Strategy 2: Freeform window launched onto the exact screen bounds of the center panel
        val rect = Rect()
        hostContainer.getGlobalVisibleRect(rect)
        val freeformOk = tryFreeformBoundsLaunch(launchIntent, rect)
        if (freeformOk) return "Launched in Freeform panel bounds (${rect.width()}x${rect.height()}): $packageName"

        // Strategy 3: Plain launch fallback so navigation still works
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(launchIntent)
            "Firmware blocked embedding; opened directly: $packageName"
        } catch (t: Throwable) {
            "Launch failed: ${t.message}"
        }
    }

    private fun tryActivityView(intent: Intent, hostContainer: ViewGroup): Boolean {
        return try {
            val avClass = Class.forName("android.app.ActivityView")
            val ctor = avClass.getConstructor(Context::class.java)
            val view = ctor.newInstance(activity) as View
            hostContainer.removeAllViews()
            hostContainer.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val startMethod: Method = avClass.getMethod("startActivity", Intent::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startMethod.invoke(view, intent)
            activityViewInstance = view
            true
        } catch (_: Throwable) {
            releaseActivityView()
            false
        }
    }

    private fun tryFreeformBoundsLaunch(intent: Intent, bounds: Rect): Boolean {
        if (bounds.width() < 100 || bounds.height() < 100) return false
        return try {
            val opts = ActivityOptions.makeBasic()
            opts.launchBounds = bounds
            // Reflection for WINDOWING_MODE_FREEFORM = 5 (API 28 hidden public method)
            runCatching {
                val m = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode", Int::class.javaPrimitiveType
                )
                m.invoke(opts, 5)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            activity.startActivity(intent, opts.toBundle())
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun releaseActivityView() {
        val av = activityViewInstance ?: return
        runCatching { av.javaClass.getMethod("release").invoke(av) }
        (av.parent as? ViewGroup)?.removeView(av)
        activityViewInstance = null
    }
}
