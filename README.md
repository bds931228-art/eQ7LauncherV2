# Chery eQ7 Launcher v2 (Android 9 / Snapdragon 6150 / 1920x720)

لانشر مخصص لسيارة **Chery eQ7** بمقاس **1920×720** يعمل بنظام **Android 9 (API 28)** مع تصميم **3D Holographic Orbital Glass**، بدون أي بيانات محاكاة أو قراءات وهمية.

## الجديد في الإصدار v2
- **خيار حجم الأيقونات والكتابة (`UiScale`):** أربعة مستويات في الإعدادات (**طبيعي / كبير / كبير جداً / أكبر**) تتكيّف معها كامل الواجهة تلقائياً:
  - ارتفاع الشريط العلوي وشريط التبويبات السفلي (9 أزرار) مع `AutoSize` لإبقاء النصوص في سطر واحد نظيف.
  - حجم شعار شيري والأيقونات ونصوص العدادات الداخلية مع تقييد عرض الأرقام داخل الحلقة لمنع التداخل.
  - تحوّل صفوف الخيارات الرباعية تلقائياً إلى **شبكة 2×2** وأشرطة الأزرار إلى تخطيط رأسي في مستويات **كبير جداً** و**أكبر**.
- **دمج أصول الصور الحقيقية (`res/drawable-nodpi/` + `BrandAssetsHelper.kt`):**
  - `ic_chery_emblem.xml` — شعار شيري المتجه في الشريط العلوي.
  - `car_tpms_top.png` — السيارة من الأعلى (مدوّرة بحيث المقدمة للأعلى) لتبويب الإطارات `TPMS`.
  - `nav_3d_bg.jpg` — خلفية الخريطة ثلاثية الأبعاد لتبويب `NAV`.
  - `car_trip_energy.jpg` — بطاقة تدفّق الطاقة لتبويب `TRIP`.
  - `car_diagnostics_xray.jpg` — بطاقة شاسيه X-ray لتبويب التشخيص `ALERTS`.
  - `car_hero_eq7.jpg` — الصورة الرئيسية للسيارة لتبويب `PHOTOS`.
- **إصلاحات البناء والأداء:** تصحيح تهريب الأسطر الجديدة (`\n`) داخل `Strings.kt`، وإصلاح إعادة استخدام `LayoutParams` في `buildSettingsView()`، وتحديث بطاقة `TPMS` فقط عند تغيّر قيم ضغط الإطارات الفعلية.

## طريقة البناء عبر GitHub Actions (بدون Android Studio)
1. ارفع محتويات مجلد `chery-eq7-launcher/` (بما فيها مجلد `.github/workflows/build-apk.yml`) إلى مستودعك على **GitHub**.
2. ادخل إلى تبويب **Actions** وشغّل البناء (أو يبدأ تلقائياً عند الدفع لفرع `main`).
3. بعد الانتهاء، حمّل **`chery-eq7-launcher-debug.apk`** من قسم **Artifacts**.

## التثبيت على شاشة Chery eQ7
```bash
adb install -r chery-eq7-launcher-debug.apk
adb shell pm grant com.chery.eq7.launcher.debug android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.chery.eq7.launcher.debug android.permission.CAMERA
# لتفعيل تضمين الخرائط (Freeform) في العمود الأوسط على Android 9:
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
```
