package com.chery.eq7.launcher.ui

import com.chery.eq7.launcher.model.CenterTab
import com.chery.eq7.launcher.model.DriveMode
import com.chery.eq7.launcher.model.Language
import com.chery.eq7.launcher.model.LeftWidget
import com.chery.eq7.launcher.model.UiScale

object Strings {
    private fun t(lang: Language, ar: String, en: String): String =
        if (lang == Language.AR) ar else en

    fun pedalTitle(l: Language) = t(l, "الضغط", "PEDAL")
    fun chargeTitle(l: Language) = t(l, "الشحن", "CHARGE")
    fun clockTitle(l: Language) = t(l, "الساعة", "CLOCK")
    fun compassTitle(l: Language) = t(l, "البوصلة", "COMPASS")
    fun speedTitle(l: Language) = t(l, "السرعة", "SPEED")

    fun leftWidgetName(l: Language, w: LeftWidget) = when (w) {
        LeftWidget.PEDAL -> pedalTitle(l)
        LeftWidget.CHARGE -> chargeTitle(l)
        LeftWidget.CLOCK -> clockTitle(l)
        LeftWidget.COMPASS -> compassTitle(l)
    }

    fun tabLabel(l: Language, tab: CenterTab) = when (tab) {
        CenterTab.NAV -> t(l, "خرائط", "NAV")
        CenterTab.CAM -> t(l, "كاميرا", "CAM")
        CenterTab.TRIP -> t(l, "رحلة", "TRIP")
        CenterTab.TPMS -> t(l, "إطارات", "TPMS")
        CenterTab.ALERTS -> t(l, "تشخيص", "ALERTS")
        CenterTab.MUSIC -> t(l, "صوت", "MUSIC")
        CenterTab.PHOTOS -> t(l, "صور", "PHOTOS")
        CenterTab.SLEEP -> t(l, "سكون", "SLEEP")
        CenterTab.SETTINGS -> t(l, "إعدادات", "SETTINGS")
    }

    fun driveModeLabel(l: Language, mode: DriveMode) = when (mode) {
        DriveMode.ECO -> t(l, "إيكو", "ECO")
        DriveMode.NORMAL -> t(l, "عادي", "NORMAL")
        DriveMode.SPORT -> t(l, "سبورت", "SPORT")
        DriveMode.ONE_PEDAL -> t(l, "ضغطة واحدة", "ONE-PEDAL")
    }

    fun uiScaleLabel(l: Language) = t(l, "حجم الأيقونات والكتابة", "TEXT & ICON SIZE")

    fun uiScaleOptionLabel(l: Language, scale: UiScale) = when (scale) {
        UiScale.NORMAL -> t(l, "طبيعي", "NORMAL")
        UiScale.LARGE -> t(l, "كبير", "LARGE")
        UiScale.XLARGE -> t(l, "كبير جداً", "X-LARGE")
        UiScale.LARGEST -> t(l, "أكبر", "LARGEST")
    }

    fun noData(l: Language) = t(l, "لا توجد بيانات", "NO SIGNAL")
    fun waitCar(l: Language) = t(l, "في انتظار بيانات السيارة", "WAITING FOR VEHICLE DATA")
    fun limitPrefix(l: Language) = t(l, "حد", "LIMIT")
    fun powerLimit(l: Language, kw: Int) = t(l, "حد ${kw} kW", "LIMIT ${kw} kW")
    fun speedLimit(l: Language, kmh: Int) = t(l, "حد ${kmh}", "LIMIT ${kmh}")
    fun regen(l: Language) = t(l, "شحن عكسي", "REGEN")

    fun settingsHeader(l: Language) = t(l, "الإعدادات", "SETTINGS")
    fun themeLabel(l: Language) = t(l, "الوضع", "THEME")
    fun night(l: Language) = t(l, "ليلي", "NIGHT")
    fun day(l: Language) = t(l, "نهاري", "DAY")
    fun gaugeModeLabel(l: Language) = t(l, "نمط العدادات", "GAUGES")
    fun digital(l: Language) = t(l, "ديجتال", "DIGITAL")
    fun numeric(l: Language) = t(l, "رقمية", "NUMERIC")
    fun langLabel(l: Language) = t(l, "اللغة", "LANGUAGE")
    fun speedAlertLabel(l: Language) = t(l, "تنبيه السرعة", "SPEED ALERT")
    fun pedalAlertLabel(l: Language) = t(l, "تنبيه الضغط", "PEDAL ALERT")
    fun driveModeLabelTitle(l: Language) = t(l, "وضع القيادة", "DRIVE MODE")
    fun navAppLabel(l: Language) = t(l, "تطبيق الخرائط", "NAV APP")
    fun chooseApp(l: Language) = t(l, "اختر تطبيقاً", "SELECT APP")
    fun on(l: Language) = t(l, "تشغيل", "ON")
    fun off(l: Language) = t(l, "إيقاف", "OFF")

    fun navTitle(l: Language) = t(l, "الخرائط المباشرة (مدمجة)", "LIVE EMBEDDED NAVIGATION")
    fun navEmbedBtn(l: Language) = t(l, "تشغيل الخرائط بالداخل", "LAUNCH INSIDE PANEL")
    fun navNotSelected(l: Language) = t(
        l,
        "اختر تطبيق خرائط مثبت (مثل Waze أو Organic Maps أو OsmAnd أو غيره) ليُعرض هنا مباشرةً بدون بيانات وهمية.",
        "Pick an installed navigation app (Waze, Organic Maps, OsmAnd, etc.) to embed live inside this center panel."
    )
    fun navAdbHint(l: Language) = t(
        l,
        "لتفعيل النوافذ المدمجة على Android 9 بدون صلاحية نظام:\nadb shell settings put global enable_freeform_support 1\nadb shell settings put global force_resizable_activities 1",
        "To enable Freeform embedding on Android 9 without system signature:\nadb shell settings put global enable_freeform_support 1\nadb shell settings put global force_resizable_activities 1"
    )

    fun scanVhal(l: Language) = t(l, "فحص خصائص VHAL بالسيارة", "SCAN REAL CAR VHAL PROPERTIES")
    fun saveVhal(l: Language) = t(l, "حفظ التقرير", "EXPORT LOG")
    fun diagTitle(l: Language) = t(l, "تشخيص المركبة", "VHAL DIAGNOSTICS")
    fun cameraNoSignal(l: Language) = t(l, "لا توجد إشارة كاميرا متاحة", "NO LIVE CAMERA SIGNAL")
    fun grantCamPerm(l: Language) = t(l, "منح صلاحية الكاميرا", "GRANT CAMERA PERMISSION")
    fun tpmsTitle(l: Language) = t(l, "ضغط الإطارات الحقيقي", "LIVE TIRE PRESSURE")
    fun tripTitle(l: Language) = t(l, "بيانات الرحلة الحية", "LIVE TRIP TELEMETRY")
    fun musicTitle(l: Language) = t(l, "التحكم بالصوت (النظام)", "SYSTEM MEDIA CONTROL")
    fun photosTitle(l: Language) = t(l, "معرض الصور", "PHOTOS")
    fun photosSubtitle(l: Language) = t(l, "افتح معرض النظام لعرض وسائط السيارة.", "Open system Gallery app for vehicle media.")
    fun sleepTitle(l: Language) = t(l, "وضع السكون — المس للاستيقاظ", "SLEEP MODE — TAP TO WAKE")
}
