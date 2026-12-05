# لقطات الشاشة (Screenshots)

هذا المجلد لحفظ لقطات شاشة حقيقية للتطبيق العامل.

## كيف تُلتقط؟
تطبيق **M3UChecker** يحتاج بيئة Android للعمل، فلا يمكن التقاط لقطات شاشة حقيقية من بيئة البناء (Termux) نفسها.
على جهاز Android حقيقي أو محاكي:

```sh
# ١. فعّل USB debugging، وتأكد أن الجهاز ظاهراً:
adb devices

# ٢. ثبّت الـAPK التجريبي وشغّله والتقط الشاشة:
sh scripts/capture-screenshots.sh m3uchecker_main
```

أو يدوياً:
```sh
adb install -r dist/M3UChecker-trial.apk
adb shell am start -n com.kadri.m3uchecker/.MainActivity
adb shell screencap -p /sdcard/shot.png
adb pull /sdcard/shot.png screenshots/shot.png
```

## ملاحظة صدق
لا تُنشر هنا أي صورة غير مولّدة فعلياً من التطبيق العامل. اللقطات تُلتقط من جهاز متصل عبر `adb shell screencap`.
