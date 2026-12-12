package com.kadri.m3uchecker.core;

import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * اختبار ذاتي مستقل لنواة المحلّل والفاحص (بدون أندرويد وبدون JUnit).
 * يُترجم بـ javac ويُشغّل بـ java. يخرج بكود 0 عند النجاح، و1 عند الفشل.
 */
public final class CoreSelfTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        testParser();
        testParserAttributes();
        testParserRelativeUrls();
        testExporter();
        testCheckerWithLocalServer();
        testXtream();
        testSmartPaste();
        testExpDate();
        testScattered();
        testCriticalFixes();
        testLatinDigitsQrAndExportNames();

        System.out.println("=====================================");
        System.out.println("النتيجة: نجح " + passed + "، فشل " + failed);
        if (failed > 0) {
            System.exit(1);
        }
        System.out.println("ALL CORE TESTS PASSED");
    }

    // ---------- المحلّل ----------

    private static void testParser() {
        String m3u = "\uFEFF#EXTM3U\n" +
                "#EXTINF:-1 tvg-id=\"bbc\" tvg-name=\"BBC\" group-title=\"أخبار\",قناة الأخبار\n" +
                "http://example.com/news.m3u8\r\n" +
                "\n" +
                "#EXTGRP:رياضة\n" +
                "#EXTINF:120,مباراة كرة قدم\n" +
                "http://example.com/match.mp4\n" +
                "# تعليق يُتجاهل\n" +
                "http://example.com/noextinf.ts\n";

        List<M3uEntry> entries = M3uParser.parse(m3u);
        check("عدد العناصر = 3", entries.size() == 3);

        M3uEntry first = entries.get(0);
        check("العنوان أول", "قناة الأخبار".equals(first.getTitle()));
        check("الرابط أول", "http://example.com/news.m3u8".equals(first.getUrl()));
        check("معرّف tvg", "bbc".equals(first.getTvgId()));
        check("اسم tvg", "BBC".equals(first.getTvgName()));
        check("مجموعة", "أخبار".equals(first.getGroupTitle()));
        check("بث مباشر duration=-1", first.getDurationSeconds() == -1);
        check("سطر EXTINF محفوظ", first.getRawExtInf() != null && first.getRawExtInf().startsWith("#EXTINF:"));

        M3uEntry second = entries.get(1);
        check("EXTGRP كمجموعة", "رياضة".equals(second.getGroupTitle()));
        check("مدة 120", second.getDurationSeconds() == 120);
        check("عنوان ثاني", "مباراة كرة قدم".equals(second.getTitle()));

        M3uEntry third = entries.get(2);
        check("عنصر بدون EXTINF", third.getTitle().isEmpty() && "http://example.com/noextinf.ts".equals(third.getUrl()));
    }

    private static void testParserAttributes() {
        // فاصلة داخل قيمة مقتبسة يجب ألا تقطع العنوان
        String m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"أ, ب\" tvg-logo=\"http://x/y.png\",قناة، المسمى\nhttp://e/x\n";
        M3uEntry e = M3uParser.parse(m3u).get(0);
        check("فاصلة داخل اقتباس خاصية", "أ, ب".equals(e.getGroupTitle()));
        check("العنوان بعد الفاصلة الصحيحة", "قناة، المسمى".equals(e.getTitle()));
        check("شعار tvg", "http://x/y.png".equals(e.getTvgLogo()));

        // قيمة غير مقتبسة
        M3uEntry e2 = M3uParser.parse("#EXTINF:-1 tvg-id=abc,اسم\nhttp://e\n").get(0);
        check("خاصية غير مقتبسة", "abc".equals(e2.getTvgId()));

        // الوسوم الإضافية
        List<M3uEntry> list = M3uParser.parse("#EXTINF:-1,x\n#EXTVLCOPT:http-referrer=http://r\nhttp://e\n");
        // #EXTVLCOPT بعد EXTINF قبل الرابط يُرفق بالعنصر
        check("وسم VLC مرفق", list.size() == 1 && list.get(0).getExtraTags().stream().anyMatch(t -> t.startsWith("#EXTVLCOPT")));
    }

    private static void testParserRelativeUrls() {
        String m3u = "#EXTM3U\n#EXTINF:-1,قناة\nstreams/live.m3u8\n";
        List<M3uEntry> entries = M3uParser.parse(m3u, "http://example.com/lists/playlist.m3u");
        check("حل المسار النسبي", "http://example.com/lists/streams/live.m3u8".equals(entries.get(0).getUrl()));
        check("الرابط الأصلي محفوظ", "streams/live.m3u8".equals(entries.get(0).getOriginalUrl()));

        List<M3uEntry> abs = M3uParser.parse(m3u, "http://example.com/lists/playlist.m3u");
        // رابط مطلق لا يتأثر
        List<M3uEntry> abs2 = M3uParser.parse("#EXTINF:-1,x\nhttp://other.com/a\n", "http://example.com/p.m3u");
        check("الرابط المطلق لا يتغيّر", "http://other.com/a".equals(abs2.get(0).getUrl()));
    }

    // ---------- التصدير ----------

    private static void testExporter() {
        String m3u = "#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",قناة أ\nhttp://e/a\n#EXTINF:-1,قناة ب\nhttp://e/b\n";
        List<M3uEntry> entries = M3uParser.parse(m3u);
        String out = PlaylistExporter.buildM3u(java.util.Collections.singletonList(entries.get(0)));
        check("التصدير يبدأ بـ EXTM3U", out.startsWith("#EXTM3U"));
        check("التصدير يحتوي العنصر المختار", out.contains("http://e/a"));
        check("التصدير لا يحتوي العنصر غير المختار", !out.contains("http://e/b"));
        check("EXTINF الأصلي محفوظ في التصدير", out.contains("#EXTINF:-1 tvg-id=\"a\",قناة أ"));

        List<M3uEntry> relative = M3uParser.parse(
                "#EXTM3U\n#EXTINF:-1,قناة\n#EXTVLCOPT:http-referrer=http://ref.example\nstreams/live.m3u8\n",
                "http://example.com/lists/list.m3u");
        String relativeOut = PlaylistExporter.buildM3u(relative);
        check("التصدير يستخدم الرابط المحلول",
                relativeOut.contains("http://example.com/lists/streams/live.m3u8"));
        check("وسم VLC بعد EXTINF وقبل الرابط",
                relativeOut.indexOf("#EXTINF") < relativeOut.indexOf("#EXTVLCOPT")
                        && relativeOut.indexOf("#EXTVLCOPT") < relativeOut.indexOf("streams/live.m3u8"));
    }

    // ---------- الفاحص على خادم محلي حقيقي ----------

    private static void testCheckerWithLocalServer() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();

        byte[] payload = "FAKE-STREAM-DATA-0123456789".getBytes(StandardCharsets.UTF_8);

        server.createContext("/ok", exchange -> respond(exchange, 200, payload));
        server.createContext("/ok-range-ignore", exchange -> respond(exchange, 200, payload)); // يتجاهل Range ويرد 200
        server.createContext("/empty", exchange -> respond(exchange, 200, new byte[0]));
        server.createContext("/html", exchange -> respond(exchange, 200,
                "<!doctype html><html><body>expired</body></html>".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/notfound", exchange -> respond(exchange, 404, new byte[0]));
        server.createContext("/error", exchange -> respond(exchange, 500, new byte[0]));
        server.createContext("/forbidden", exchange -> respond(exchange, 403, new byte[0]));
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/ok");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/redirect-loop", exchange -> {
            exchange.getResponseHeaders().add("Location", "/redirect-loop");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        // خادم لا يدعم Range ويرد 416 عند وجودها
        server.createContext("/no-range", exchange -> {
            if (exchange.getRequestHeaders().containsKey("Range")) {
                respond(exchange, 416, new byte[0]);
            } else {
                respond(exchange, 200, payload);
            }
        });

        server.start();
        try {
            StreamChecker checker = new StreamChecker();
            String base = "http://127.0.0.1:" + port;

            CheckResult ok = checker.check(base + "/ok", 3000);
            check("200 => WORKING", ok.getStatus() == StreamStatus.WORKING);
            check("رمز 200", ok.getHttpCode() == 200);

            check("تجاهل Range => WORKING", checker.check(base + "/ok-range-ignore", 3000).getStatus() == StreamStatus.WORKING);
            check("416 => إعادة المحاولة بلا Range => WORKING", checker.check(base + "/no-range", 3000).getStatus() == StreamStatus.WORKING);
            check("200 فارغ => BROKEN", checker.check(base + "/empty", 3000).getStatus() == StreamStatus.BROKEN);
            check("200 HTML => BROKEN", checker.check(base + "/html", 3000).getStatus() == StreamStatus.BROKEN);

            CheckResult nf = checker.check(base + "/notfound", 3000);
            check("404 => BROKEN", nf.getStatus() == StreamStatus.BROKEN && nf.getHttpCode() == 404);

            check("500 => BROKEN", checker.check(base + "/error", 3000).getStatus() == StreamStatus.BROKEN);
            check("403 => BROKEN", checker.check(base + "/forbidden", 3000).getStatus() == StreamStatus.BROKEN);

            CheckResult red = checker.check(base + "/redirect", 3000);
            check("إعادة توجيه 302 => WORKING", red.getStatus() == StreamStatus.WORKING);
            check("الرابط النهائي بعد التوجيه", red.getFinalUrl().endsWith("/ok"));

            check("حلقة إعادة توجيه => BROKEN", checker.check(base + "/redirect-loop", 3000).getStatus() == StreamStatus.BROKEN);

            // منفذ مغلق => BROKEN (رفض الاتصال)
            CheckResult refused = checker.check("http://127.0.0.1:" + (port + 1) + "/x", 2000);
            check("رفض الاتصال => BROKEN", refused.getStatus() == StreamStatus.BROKEN);

            // مضيف غير موجود => BROKEN
            check("مضيف غير موجود => BROKEN",
                    checker.check("http://nonexistent.invalid/x", 3000).getStatus() == StreamStatus.BROKEN);

            // بروتوكول غير مدعوم => UNSUPPORTED
            check("rtmp => UNSUPPORTED", checker.check("rtmp://example.com/live", 1000).getStatus() == StreamStatus.UNSUPPORTED);
            check("rtsp => UNSUPPORTED", checker.check("rtsp://example.com/live", 1000).getStatus() == StreamStatus.UNSUPPORTED);
            check("udp => UNSUPPORTED", checker.check("udp://@239.0.0.1:1234", 1000).getStatus() == StreamStatus.UNSUPPORTED);

            // رابط فارغ => BROKEN
            check("رابط فارغ => BROKEN", checker.check("", 1000).getStatus() == StreamStatus.BROKEN);
        } finally {
            server.stop(0);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int code, byte[] body) {
        try {
            exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                OutputStream os = exchange.getResponseBody();
                os.write(body);
                os.close();
            }
            exchange.close();
        } catch (Exception e) {
            // تجاهل
        }
    }

    // ---------- Smart Paste ----------

    private static void testSmartPaste() {
        String blob =
                "http://l1.example.com:8080/get.php?username=u1&password=p1&type=m3u_plus\n"
                + "http://l2.example.com:8080/get.php?username=u2&password=p2&type=m3u\n"
                + "list: http://cdn.example.com/list.m3u\n"
                + "http://v.example.com/movie.mp4\n"
                + "http://l3.example.com:25461\nUsername: user3\nPassword: pass3";
        List<PastedServer> list = SmartPasteAnalyzer.extract(blob);
        int x = 0, m = 0, s = 0;
        for (PastedServer p : list) {
            if (p.type == PastedType.XTREAM) x++;
            else if (p.type == PastedType.M3U_URL) m++;
            else s++;
        }
        check("SmartPaste Xtream >=3", x >= 3);
        check("SmartPaste M3U", m >= 1);
        check("SmartPaste STREAM", s >= 1);
        check("SmartPaste موسوم user/pass",
                list.stream().anyMatch(p -> p.type == PastedType.XTREAM && "user3".equals(p.username) && "pass3".equals(p.password)));
        check("SmartPaste إزالة تكرار",
                SmartPasteAnalyzer.extract("http://a.com/get.php?username=u&password=p http://a.com/get.php?username=u&password=p").size() == 1);
    }

    // ---------- exp_date ----------

    private static void testExpDate() {
        check("unix sec", XtreamSupport.parseExpDate("1735689600") == 1735689600000L);
        check("unix ms", XtreamSupport.parseExpDate("1735689600000") == 1735689600000L);
        check("null unlimited", XtreamSupport.parseExpDate("null") == -1);
        check("empty unlimited", XtreamSupport.parseExpDate("") == -1);
        check("0 unlimited", XtreamSupport.parseExpDate("0") == -1);
        check("Unlimited unlimited", XtreamSupport.parseExpDate("Unlimited") == -1);
        check("iso date", XtreamSupport.parseExpDate("2026-12-31") > 0);
        check("iso datetime", XtreamSupport.parseExpDate("2026-12-31 23:59:59") > 0);
        check("dd/MM/yyyy", XtreamSupport.parseExpDate("31/12/2026") > 0);
        check("MM/dd/yyyy", XtreamSupport.parseExpDate("12/31/2026") > 0);
        check("isUnlimited", XtreamSupport.isUnlimitedExp("0") && XtreamSupport.isUnlimitedExp(null) && !XtreamSupport.isUnlimitedExp("1735689600"));
    }

    private static void testScattered() {
        java.util.List<PastedServer> a = SmartPasteAnalyzer.extract("x line.example.com:8080:u:p y");
        check("host:port:user:pass", a.stream().anyMatch(p -> p.type == PastedType.XTREAM && "u".equals(p.username)));
        java.util.List<PastedServer> b = SmartPasteAnalyzer.extract("line.example.com:8080|u|p");
        check("host:port|user|pass", b.stream().anyMatch(p -> p.type == PastedType.XTREAM && "p".equals(p.password)));
        java.util.List<PastedServer> c = SmartPasteAnalyzer.extract("line.example.com|8080|u|p");
        check("host|port|user|pass", c.stream().anyMatch(p -> p.type == PastedType.XTREAM && p.server.contains("line.example.com:8080")));
        check("scattered dedupe", SmartPasteAnalyzer.extract("h.example.com:8080:u:p h.example.com:8080:u:p").size() == 1);
    }

    // ---------- Xtream ----------

    private static void testXtream() {
        XtreamCredentials c = XtreamSupport.detectFromUrl(
                "http://line.example.com:8080/get.php?username=user1&password=pass2&type=m3u&output=ts");
        check("Xtream get.php مرصود", c != null);
        check("Xtream server", c != null && "http://line.example.com:8080".equals(c.server));
        check("Xtream username", c != null && "user1".equals(c.username));
        check("Xtream password", c != null && "pass2".equals(c.password));

        XtreamCredentials c2 = XtreamSupport.detectFromUrl("https://tv.example.com/iptv/get.php?username=u&password=p");
        check("Xtream تحت مسار", c2 != null && "https://tv.example.com/iptv".equals(c2.server));

        check("M3U عادي ليس Xtream", XtreamSupport.detectFromUrl("http://example.com/list.m3u") == null);
        check("rtmp ليس Xtream", XtreamSupport.detectFromUrl("rtmp://x/y") == null);

        String api = XtreamSupport.buildPlayerApiUrl("line.example.com:8080/", "user1", "p@ss word");
        check("بناء player_api",
                "http://line.example.com:8080/player_api.php?username=user1&password=p%40ss+word".equals(api));

        check("normalizeServer",
                "http://line.example.com:8080".equals(XtreamSupport.normalizeServer("line.example.com:8080/get.php")));

        long now = 1_000_000_000_000L;
        check("أيام متبقية 3", XtreamSupport.daysRemaining(now + 3L * 86_400_000L, now) == 3);
        check("لا انتهاء", XtreamSupport.daysRemaining(-1, now) == -1);
    }

    // ---------- أدوات ----------

    private static void testCriticalFixes() {
        List<M3uEntry> lower = M3uParser.parse(
                "#EXTM3U\n#extinf:-1 GROUP-TITLE=\"News\",Channel\nhttp://e/live\n");
        check("EXTINF بأحرف صغيرة", lower.size() == 1 && "Channel".equals(lower.get(0).getTitle()));
        check("group-title دون حساسية لحالة الأحرف", "News".equals(lower.get(0).getGroupTitle()));

        check("normalizeServer يقبل HTTP كبيرة وquery",
                "http://Example.com".equals(
                        XtreamSupport.normalizeServer("HTTP://Example.com/get.php?username=u")));
        XtreamCredentials ipv6 = XtreamSupport.detectFromUrl(
                "http://[::1]:8080/get.php?username=u&password=p");
        check("Xtream IPv6 يحتفظ بالأقواس", ipv6 != null && "http://[::1]:8080".equals(ipv6.server));
        check("Xtream كلمة مرور فارغة مرفوضة",
                XtreamSupport.detectFromUrl("http://h/get.php?username=u&password=") == null);

        List<PastedServer> labeled = SmartPasteAnalyzer.extract(
                "http://h.example.com:8080\nUsername: a\nPassword: b\nUsername: c\nPassword: d");
        check("لصق ذكي يستخرج حسابين موسومين",
                labeled.stream().filter(x -> x.type == PastedType.XTREAM).count() == 2);
        List<PastedServer> hls = SmartPasteAnalyzer.extract("http://cdn.example.com/channel.m3u8");
        check("m3u8 منفرد يصنف بثاً",
                hls.size() == 1 && hls.get(0).type == PastedType.STREAM_URL);
    }

    private static void testLatinDigitsQrAndExportNames() {
        check("أرقام عربية مشرقية تصبح لاتينية",
                "0123456789".equals(LatinDigits.normalize("\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669")));
        check("أرقام فارسية تصبح لاتينية",
                "123".equals(LatinDigits.normalize("\u06F1\u06F2\u06F3")));
        check("نص بلا أرقام عربية يبقى كما هو",
                "abc 123".equals(LatinDigits.normalize("abc 123")));

        String name = ExportNames.playlistsTxtFileName(1_765_000_000_000L);
        check("اسم ملف Playlists بتاريخ ووقت وأرقام لاتينية",
                name.matches("Playlists_\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}\\.txt"));
        check("اسم ملف آمن", "user_1".equals(ExportNames.safeFileBase("user/1", "x")));

        QrCode qr = QrCode.encodeText(
                "http://example.com:8080/get.php?username=user1&password=pass1&type=m3u&output=ts",
                QrCode.Ecc.MEDIUM);
        check("QR بحجم صالح", qr.size >= 21 && (qr.size - 17) % 4 == 0);
        check("QR نمط الباحث في الزوايا",
                qr.getModule(0, 0) && qr.getModule(6, 0) && !qr.getModule(7, 0)
                        && qr.getModule(0, 6) && qr.getModule(qr.size - 1, 0));
        StringBuilder longUrl = new StringBuilder("http://example.com/get.php?username=");
        for (int i = 0; i < 160; i++) longUrl.append('a');
        check("QR لرابط طويل", QrCode.encodeText(longUrl.toString(), QrCode.Ecc.MEDIUM).size > qr.size);
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }
}
