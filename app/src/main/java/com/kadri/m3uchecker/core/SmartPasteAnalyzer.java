package com.kadri.m3uchecker.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * لصق ذكي: يستخرج من نص كبير عدة سيرفرات/حسابات دفعة واحدة.
 * يستخرج: سيرفرات Xtream (رابط + اسم مستخدم + كلمة مرور، داخل الرابط أو بشكل موسوم)،
 * روابط قوائم M3U/M3U8/M3U Plus، وروابط بث منفردة. نقية بلا Android.
 */
public final class SmartPasteAnalyzer {

    private static final Pattern URL_PATTERN =
            Pattern.compile("https?://[^\\s\"'<>\\\\]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern USER_LABEL = Pattern.compile(
            "(?i)(?:user(?:name)?|login|u|اسم[_ ]?المستخدم|المستخدم)\\s*[:=]\\s*([^\\s,;|]+)");
    private static final Pattern PASS_LABEL = Pattern.compile(
            "(?i)(?:pass(?:word)?|pwd|p|كلمة[_ ]?(?:المرور|مرور)|الباسورد)\\s*[:=]\\s*([^\\s,;|]+)");

    private static final Pattern HOST_LABEL = Pattern.compile(
            "(?im)(?:host|server|url|address|سيرفر|الخادم|السيرفر|العنوان|رابط)\\s*[:=]\\s*(https?://[^\\s,;|]+|[a-z0-9.-]+)");
    private static final Pattern PORT_LABEL = Pattern.compile(
            "(?im)(?:port|منفذ|المنفذ)\\s*[:=]\\s*(\\d{2,5})");

    private SmartPasteAnalyzer() { }

    public static List<PastedServer> extract(String blob) {
        List<PastedServer> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (blob == null || blob.trim().isEmpty()) return out;

        // 1) الروابط داخل نص
        Matcher urlMatcher = URL_PATTERN.matcher(blob);
        List<String> urls = new ArrayList<>();
        while (urlMatcher.find()) urls.add(cleanUrl(urlMatcher.group()));

        String masked = URL_PATTERN.matcher(blob).replaceAll(" "); // إخفاء الروابط للبحث عن التسميات

        // بيانات موسومة (label) لخارج الروابط؛ قد تحتوي عدة حسابات
        List<String> labeledUsers = allGroups(USER_LABEL, masked);
        List<String> labeledPasses = allGroups(PASS_LABEL, masked);

        for (String url : urls) {
            // Xtream داخل الرابط
            XtreamCredentials xc = XtreamSupport.detectFromUrl(url);
            if (xc != null) {
                add(out, seen, new PastedServer(PastedType.XTREAM, xc.server, xc.username, xc.password, null, url));
                continue;
            }
            if (looksM3u(url)) {
                add(out, seen, new PastedServer(PastedType.M3U_URL, null, null, null, url, url));
            } else {
                add(out, seen, new PastedServer(PastedType.STREAM_URL, null, null, null, url, url));
            }
        }

        // 2) Xtream بشكل موسوم خارج الرابط (سيرفر + user + pass)، مع Host/Port منفصلين
        int labeledPairs = Math.min(labeledUsers.size(), labeledPasses.size());
        if (labeledPairs > 0) {
            String server = findServerUrl(urls, masked);
            String labeledHost = firstGroup(HOST_LABEL, masked);
            String labeledPort = firstGroup(PORT_LABEL, masked);
            if (server == null && labeledHost != null) server = labeledHost;
            if (server != null) {
                if (labeledPort != null && server.matches("(?i)https?://[^/:]+")) {
                    server = server + ":" + labeledPort;
                } else if (labeledPort != null && !server.contains("://")
                        && !server.matches("(?i).*:\\d{2,5}.*") && !server.contains("/")) {
                    server = server + ":" + labeledPort;
                }
                for (int i = 0; i < labeledPairs; i++) {
                    add(out, seen, new PastedServer(PastedType.XTREAM,
                            XtreamSupport.normalizeServer(server),
                            labeledUsers.get(i), labeledPasses.get(i), null, "labeled"));
                }
            }
        }

        // 3) صيغ مفصولة بنقطتين/أنابيب/فواصل: host:port:user:pass ، host:port|user|pass ، host|port|user|pass
        for (PastedServer ps : extractSeparated(blob)) {
            add(out, seen, ps);
        }

        return out;
    }

    /** يستخرج حسابات بصيغ مفصولة داخل أسطر/أنابيب/فواصل. */
    private static List<PastedServer> extractSeparated(String blob) {
        List<PastedServer> out = new ArrayList<>();
        // host:port:user:pass  (ليس رابطاً)
        java.util.regex.Matcher m1 = java.util.regex.Pattern.compile(
                "(?im)(?:^|[\\s|,])(?!https?://)([a-z0-9.-]+):(\\d{2,5}):([^\\s:|,/]+):([^\\s:|,/]+)")
                .matcher(blob);
        while (m1.find()) {
            addSep(out, m1.group(1), m1.group(2), m1.group(3), m1.group(4));
        }
        // host:port|user|pass  أو  host|port|user|pass
        java.util.regex.Matcher m2 = java.util.regex.Pattern.compile(
                "(?im)(?:^|[\\s,])([a-z0-9.-]+)[:|](\\d{2,5})[:|]([^\\s:|,/]+)[:|]([^\\s:|,/]+)")
                .matcher(blob);
        while (m2.find()) {
            addSep(out, m2.group(1), m2.group(2), m2.group(3), m2.group(4));
        }
        return out;
    }

    private static void addSep(List<PastedServer> out, String host, String port, String user, String pass) {
        if (host == null || host.isEmpty() || user == null || pass == null) return;
        if (host.startsWith("http")) return;
        String server = XtreamSupport.normalizeServer(host + ":" + port);
        out.add(new PastedServer(PastedType.XTREAM, server, user, pass, null, host + ":" + port + ":" + user));
    }

    // ---- أدوات ----

    private static boolean looksM3u(String url) {
        String u = url.toLowerCase(java.util.Locale.ROOT);
        // A bare .m3u8 is usually one HLS channel, not a channel playlist.
        return u.contains(".m3u?") || u.endsWith(".m3u") || u.contains("m3u_plus")
                || u.contains("type=m3u") || u.contains("get.php");
    }

    private static String findServerUrl(List<String> urls, String masked) {
        for (String u : urls) {
            if (XtreamSupport.detectFromUrl(u) == null && !looksM3u(u)) return u;
            // سيرفر Xtream بلا بيانات: خذ جذره
            if (u.toLowerCase().contains("get.php")) return XtreamSupport.normalizeServer(u);
        }
        // host:port مجرد في نص مقنّع
        Matcher m = Pattern.compile("(?i)(https?://[^\\s]+|\\b[a-z0-9.-]+:\\d{2,5}\\b)").matcher(masked);
        if (m.find()) return m.group(1);
        return null;
    }

    private static String firstGroup(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1).trim() : null;
    }

    private static List<String> allGroups(Pattern p, String s) {
        List<String> values = new ArrayList<>();
        Matcher m = p.matcher(s);
        while (m.find()) values.add(m.group(1).trim());
        return values;
    }

    private static String cleanUrl(String url) {
        String u = url.trim();
        // إزالة ترقيم لاحق
        while (!u.isEmpty()) {
            char c = u.charAt(u.length() - 1);
            if (c == '.' || c == ',' || c == ';' || c == '!' || c == '?' || c == ')' || c == ']' || c == '}' || c == '"' || c == '\'') {
                u = u.substring(0, u.length() - 1);
            } else break;
        }
        return u;
    }

    private static void add(List<PastedServer> out, Set<String> seen, PastedServer s) {
        if (seen.add(s.key())) out.add(s);
    }
}
