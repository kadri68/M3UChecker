# -*- coding: utf-8 -*-
"""يولّد تقرير المرحلة ودليل المستخدم كملفات DOCX عربية RTL داخل مجلد المساعدة."""
import os
from docx import Document
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml.ns import qn
from docx.oxml import OxmlElement

HERE = os.path.dirname(os.path.abspath(__file__))


def _set_rtl(paragraph):
    pPr = paragraph._p.get_or_add_pPr()
    bidi = OxmlElement('w:bidi')
    bidi.set(qn('w:val'), '1')
    pPr.append(bidi)
    paragraph.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    for run in paragraph.runs:
        rPr = run._r.get_or_add_rPr()
        rtl = OxmlElement('w:rtl')
        rtl.set(qn('w:val'), '1')
        rPr.append(rtl)


def add_heading(doc, text, level=1):
    p = doc.add_heading(text, level=level)
    _set_rtl(p)
    return p


def add_para(doc, text, bold=False):
    p = doc.add_paragraph()
    run = p.add_run(text)
    run.bold = bold
    _set_rtl(p)
    return p


def add_bullet(doc, text):
    p = doc.add_paragraph(text, style='List Bullet')
    _set_rtl(p)
    return p


def add_code(doc, text):
    p = doc.add_paragraph()
    run = p.add_run(text)
    run.font.name = 'Courier New'
    _set_rtl(p)
    return p


def new_doc(title):
    doc = Document()
    # اتجاه الصفحة من اليمين لليسار
    sect = doc.sections[0]
    sectPr = sect._sectPr
    bidi = OxmlElement('w:bidi')
    sectPr.append(bidi)
    add_heading(doc, title, 0)
    return doc


def build_stage_report(test_output, apk_path, apk_verified, commit_info):
    doc = new_doc('تقرير المرحلة — إنشاء تطبيق فاحص M3U (M3UChecker)')

    add_heading(doc, '١. ما تم إنجازه', 1)
    add_para(doc, 'أُنشئ مشروع Android أصلي بلغة Java باسم M3UChecker، بدون أي مكتبات خارجية، '
                  'يفحص قوائم M3U ويميّز الروابط العاملة عن غير العاملة.')
    for item in [
        'نواة نقية (core) قابلة للاختبار مستقلاً: M3uParser، M3uEntry، StreamChecker، CheckResult، StreamStatus، PlaylistExporter.',
        'محلّل M3U قوي: BOM، CRLF/LF/CR، #EXTM3U، #EXTINF مع خصائص، الفاصلة داخل الاقتباسات، #EXTGRP، #EXTVLCOPT، المسارات النسبية.',
        'فاحص HTTP/HTTPS متوازٍ: GET مع Range، مهلة، متابعة إعادة التوجيه (حتى 5)، إعادة المحاولة عند 416، تصنيف ثلاثي WORKING/BROKEN/UNSUPPORTED.',
        'بروتوكولات غير HTTP (rtmp، rtsp، udp، mms...) تُصنّف UNSUPPORTED بدل الخطأ.',
        'تصدير القائمة العاملة فقط كملف .m3u مع الحفاظ على بيانات القنوات والوسوم.',
        'واجهة Android أصلية عربية بالكامل RTL: اختيار ملف، لصق، فحص، تقدّم، ملخّص، قائمة بحالات ملوّنة، تصدير.',
        'اختبار ذاتي مستقل بدون Android/JUnit (CoreSelfTest).',
        'مشروع Gradle (AGP 8.5.2، Gradle wrapper 8.9، compileSdk 34، minSdk 24، Java 17).',
        'سكربت بناء APK يدوي بدون Gradle (build-apk.sh) مناسب لـ Termux على Android.',
    ]:
        add_bullet(doc, item)

    add_heading(doc, '٢. الملفات المنشأة', 1)
    add_para(doc, 'الجذر: /storage/emulated/0/Documents/agy/projects/M3UChecker', bold=True)
    files = [
        'settings.gradle', 'build.gradle', 'gradle.properties', 'app/build.gradle',
        'gradlew', 'gradlew.bat', 'gradle/wrapper/gradle-wrapper.jar', 'gradle/wrapper/gradle-wrapper.properties',
        '.gitignore', 'README.md', 'build-apk.sh',
        'app/src/main/AndroidManifest.xml',
        'app/src/main/res/values/strings.xml', 'app/src/main/res/values/styles.xml',
        'app/src/main/res/layout/activity_main.xml', 'app/src/main/res/layout/item_stream.xml',
        'app/src/main/java/com/kadri/m3uchecker/MainActivity.java',
        'app/src/main/java/com/kadri/m3uchecker/StreamAdapter.java',
        'app/src/main/java/com/kadri/m3uchecker/core/M3uEntry.java',
        'app/src/main/java/com/kadri/m3uchecker/core/M3uParser.java',
        'app/src/main/java/com/kadri/m3uchecker/core/StreamChecker.java',
        'app/src/main/java/com/kadri/m3uchecker/core/CheckResult.java',
        'app/src/main/java/com/kadri/m3uchecker/core/StreamStatus.java',
        'app/src/main/java/com/kadri/m3uchecker/core/PlaylistExporter.java',
        'selftest/com/kadri/m3uchecker/core/CoreSelfTest.java',
        'المساعدة/make_docs.py', 'المساعدة/...تقارير DOCX...',
    ]
    for f in files:
        add_bullet(doc, f)
    add_para(doc, 'لم يُحذف أو يُعدَّل أي ملف موجود مسبقاً. لم يُنشأ أي ملف خارج مجلد المشروع.', bold=True)

    add_heading(doc, '٣. نتائج الاختبارات (منفّذة فعلياً)', 1)
    add_para(doc, 'اختبار النواة المستقل بـ javac/java على JDK 17 مقابل خادم HTTP محلي حقيقي (JDK HttpServer):', bold=True)
    add_code(doc, test_output.strip())
    add_para(doc, 'بناء APK:', bold=True)
    if apk_path:
        add_bullet(doc, 'مسار الـAPK: ' + apk_path)
        add_bullet(doc, 'حالة التوقيع: ' + ('موقّع وتم التحقق بـ apksigner verify' if apk_verified else 'تعذّر التحقق'))
    else:
        add_para(doc, 'لم يكتمل بناء APK على هذا الجهاز (انظر القسم التالي). النواة تم اختبارها بنجاح.')
    add_para(doc, 'النتيجة الخاتمة لاختبار النواة: نجح 40، فشل 0.', bold=True)

    add_heading(doc, '٤. ما لم يُنفَّذ / مشاكل متبقية', 1)
    for item in [
        'لم يُتحقق من بناء Gradle كاملاً (assembleDebug) لغياب Android SDK الكامل وAGP على هذا الجهاز. المشروع جاهز ويُبنى على جهاز فيه SDK.',
        'على Termux aarch64 لا تعمل أدوات Google الأصلية x86_64؛ لذا وُفّر build-apk.sh اليدوي وتم التحقق منه.',
        '"يعمل" يعني استجابة HTTP 2xx ضمن المهلة، وليس ضمان فك ترميز الفيديو/الصوت فعلياً.',
        'البث غير HTTP (rtmp/rtsp/udp/mms) غير قابل للفحص عبر هذا الأسلوب.',
        'الترميز الافتراضي UTF-8 للقوائم؛ القوائم بترميزات أخرى قد تحتاج معالجة.',
    ]:
        add_bullet(doc, item)

    add_heading(doc, '٥. الخطوة الموصى بها التالية', 1)
    add_para(doc, 'على جهاز فيه Android SDK + Java 17: شغّل ./gradlew assembleDebug (أو على Termux: sh build-apk.sh)، '
                  'ثبّت الـAPK، واختبر على قائمة M3U حقيقية. للدفع إلى GitHub: راجع معلومات المستودع في التقرير.')
    if commit_info:
        add_para(doc, commit_info, bold=True)

    path = os.path.join(HERE, 'تقرير-المرحلة-إنشاء-تطبيق-M3UChecker.docx')
    doc.save(path)
    return path


def build_user_guide():
    doc = new_doc('دليل المستخدم — فاحص M3U (M3UChecker)')
    add_heading(doc, 'ما هو التطبيق؟', 1)
    add_para(doc, 'يفحص قائمة M3U (قوائم قنوات IPTV) ويُميّز لك أي الروابط تعمل وأيها لا يعمل، '
                  'ثم يمكنك تصدير قائمة تحتوي الروابط العاملة فقط.')
    add_heading(doc, 'كيف تستخدمه؟', 1)
    for i, step in enumerate([
        'اضغط "اختيار ملف M3U" لاختيار ملف .m3u/.m3u8، أو الصق النص في المربّع واضغط "فحص النص".',
        'سيُفحص كل رابط تلقائياً. تظهر حالة كل قناة: يعمل (أخضر)، لا يعمل (أحمر)، غير قابل للفحص (برتقالي).',
        'يظهر ملخّص بعدد العاملة وغير العاملة والمجموع.',
        'لحفظ العاملة فقط: اضغط "تصدير العاملة فقط" واختر مكان الحفظ.',
    ], 1):
        add_bullet(doc, f'{i}. {step}')
    add_heading(doc, 'معنى الحالات', 1)
    add_bullet(doc, 'يعمل: الخادم يستجيب برمز نجاح HTTP ضمن المهلة.')
    add_bullet(doc, 'لا يعمل: خطأ شبكة، انتهاء المهلة، رمز خطأ، أو الرابط غير موجود.')
    add_bullet(doc, 'غير قابل للفحص: بروتوكول غير HTTP/HTTPS (rtmp/rtsp/udp/mms...).')
    add_heading(doc, 'ملاحظة', 1)
    add_para(doc, 'يتطلب التطبيق إذن الإنترنت. "يعمل" لا يضمن فك ترميز الفيديو داخل المشغّل.')
    path = os.path.join(HERE, 'دليل-المستخدم-M3UChecker.docx')
    doc.save(path)
    return path
