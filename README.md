# فاحص M3U (M3UChecker)

تطبيق **Android أصلي (Java)** لفحص قوائم **M3U**: يحمّل قائمة (ملف `.m3u/.m3u8` أو نص ملصق)،
يفحص كل رابط، ويُميّز الروابط **العاملة** عن **غير العاملة**، ويصدّر القائمة العاملة فقط.

## الميزات
- تحميل قائمة M3U من ملف أو لصق النص مباشرة.
- فحص متوازٍ للروابط (افتراضياً 8 خيوط، مهلة 8 ثوانٍ لكل رابط).
- التصنيف الثلاثي:
  - ✅ **يعمل** (WORKING): رد HTTP 2xx ضمن المهلة.
  - ❌ **لا يعمل** (BROKEN): خطأ شبكة / مهلة / رمز حالة غير ناجح / إعادة توجيه فاشلة.
  - ⚠️ **غير قابل للفحص** (UNSUPPORTED): بروتوكول غير HTTP/HTTPS مثل `rtmp`، `rtsp`، `udp`، `mms`.
- متابعة إعادة التوجيه (حتى 5)، ودعم `Range` مع التعامل مع خوادم 416.
- الحفاظ على بيانات القناة: `#EXTINF`، `tvg-id`, `tvg-name`, `tvg-logo`, `group-title`, `#EXTGRP`, والوسوم الإضافية.
- تحليل M3U قوي: BOM، CRLF/LF/CR، الفاصلة داخل الاقتباسات، المسارات النسبية.
- تصدير القائمة العاملة فقط كملف `.m3u`.
- **ثنائي اللغة:** عربي + إنجليزي، اتجاه RTL/LTR تلقائي، واختيار اللغة.
- **واجهة محسّنة:** بطاقات، ألوان، شارات حالة، سمة فاتحة/داكنة.
- **إعدادات تخصيص:** اللغة، السمة، حجم الخط (واضح)، مهلة الفحص، عدد الفحوصات المتوازية.
- **تحميل قائمة M3U من رابط** (http/https) مع استمرار العمل مع الملفات والنص.
- **سيرفر Xtream:** رصد تلقائي لبيانات Xtream من رابط القائمة، وشاشة مخصصة تعرض **الحالة + تاريخ انتهاء الصلاحية + الأيام المتبقية** + الاتصالات عبر `player_api.php`.
- خط واضح (sans-serif) وحجم خط قابل للتخصيص.
- **بدون مكتبات خارجية** — Android SDK وJava فقط. لا يحتاج AndroidX.

## البنية
```
app/src/main/java/com/kadri/m3uchecker/
  MainActivity.java            الشاشة الرئيسية + التزامن + SAF + التصدير
  XtreamActivity.java          شاشة فحص حساب Xtream
  SmartPasteActivity.java      اللصق الذكي والفحص المتعدد
  SettingsActivity.java        الإعدادات
  StreamAdapter.java           عرض النتائج
  core/
    M3uEntry.java              نموذج عنصر M3U
    M3uParser.java             محلّل M3U
    StreamChecker.java         فاحص HTTP/HTTPS
    CheckResult.java           نتيجة الفحص
    StreamStatus.java          تصنيف الحالة
    PlaylistExporter.java      تصدير M3U
selftest/.../CoreSelfTest.java اختبار ذاتي مستقل (بدون Android/JUnit)
```

## البناء (يتطلب Android SDK)
```
# مع Gradle wrapper (بعد توليده) أو Gradle مثبتاً:
./gradlew assembleDebug
```
- `minSdk 24`، `compileSdk 34`، `targetSdk 34`، Java 17.
- AGP `8.5.2`، Gradle wrapper `8.9`.
- الصلاحيات المطلوبة: `INTERNET`, `ACCESS_NETWORK_STATE`.
- يسمح التطبيق بـ HTTP غير المشفر لأن كثيراً من سيرفرات Xtream/IPTV التي يفحصها المستخدم لا توفر HTTPS. بيانات الدخول المرسلة إلى سيرفر HTTP ليست مشفرة، لذا يُفضّل HTTPS متى توفر.

## اختبار النواة مستقلاً (بدون Android SDK)
```sh
javac -encoding UTF-8 --add-modules jdk.httpserver -d /tmp/m3u-out \
  app/src/main/java/com/kadri/m3uchecker/core/*.java \
  selftest/com/kadri/m3uchecker/core/CoreSelfTest.java
java --add-modules jdk.httpserver -cp /tmp/m3u-out \
  com.kadri.m3uchecker.core.CoreSelfTest
```
يشغّل اختبارات النواة على المحلّل والفاحص ضد خادم HTTP محلي حقيقي.

## ملاحظة مهمة حول معنى "يعمل"
الفحص على مستوى **HTTP/HTTPS**: "يعمل" = الخادم يستجيب برمز `2xx` ضمن المهلة، وليس ضمان
أن المشغّل سيفكّ ترميز الفيديو/الصوت. بروتوكولات البث غير HTTP لا تُفحص وتُصنّف "غير قابل للفحص".
