package com.kadri.m3uchecker.core;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * أدوات نقية لاكتشاف روابط سيرفر Xtream Codes وبناء رابط API (player_api.php).
 * Xtream يوفّر قائمة M3U عبر:
 *   http://host:port/get.php?username=USER&password=PASS&type=m3u&output=ts
 * ويوفّر معلومات الحساب (منها تاريخ الانتهاء) عبر:
 *   http://host:port/player_api.php?username=USER&password=PASS
 */
public final class XtreamSupport {

    private XtreamSupport() { }

    /** يحاول استخراج بيانات Xtream من رابط قائمة M3U؛ يعيد null إن لم يكن Xtream. */
    public static XtreamCredentials detectFromUrl(String url) {
        if (url == null || url.trim().isEmpty()) return null;
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return null;
            if (!(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) return null;

            Map<String, String> params = parseQuery(uri.getRawQuery());
            String username = first(params, "username", "user", "u");
            String password = first(params, "password", "pass", "pwd", "p");
            if (username == null || password == null || username.isEmpty() || password.isEmpty()) return null;

            // التأكد أنه رابط Xtream (get.php / player_api.php / panel_api.php / أو مجرد username+password)
            String path = uri.getPath() == null ? "" : uri.getPath();
            String lowerPath = path.toLowerCase(java.util.Locale.ROOT);
            boolean knownEndpoint = lowerPath.endsWith("get.php") || lowerPath.endsWith("player_api.php")
                    || lowerPath.endsWith("panel_api.php") || lowerPath.endsWith("xmltv.php");
            if (!knownEndpoint && !params.containsKey("username")) return null;

            // URI.getHost() already retains IPv6 brackets.
            String hostForUrl = host;
            String server = scheme.toLowerCase(java.util.Locale.ROOT) + "://" + hostForUrl
                    + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
            // مسار أساسي قبل الملف (مثل /iptv) إن وُجد، مع الحفاظ على حالة الأحرف
            String base = basePath(path);
            if (!base.isEmpty()) server += base;

            return new XtreamCredentials(server, decode(username), decode(password));
        } catch (Exception e) {
            return null;
        }
    }

    /** يبني رابط player_api.php من server + username + password. */
    public static String buildPlayerApiUrl(String server, String username, String password) {
        String base = normalizeServer(server);
        return base + "/player_api.php?username=" + enc(username) + "&password=" + enc(password);
    }

    /** يبني رابط قائمة M3U من Xtream (get.php). */
    public static String buildM3uUrl(String server, String username, String password) {
        String base = normalizeServer(server);
        return base + "/get.php?username=" + enc(username) + "&password=" + enc(password) + "&type=m3u&output=ts";
    }

    /** يطبّع عنوان السيرفر: يزيل الشرطة الأخيرة ويضيف http:// إن غاب البروتوكول. */
    public static String normalizeServer(String server) {
        if (server == null) return "";
        String s = server.trim();
        if (s.isEmpty()) return "";
        // A pasted endpoint may carry a query string; the server base never does.
        int query = s.indexOf('?');
        if (query >= 0) s = s.substring(0, query);
        int fragment = s.indexOf('#');
        if (fragment >= 0) s = s.substring(0, fragment);
        String lower = s.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("http://")) s = "http://" + s.substring(7);
        else if (lower.startsWith("https://")) s = "https://" + s.substring(8);
        else s = "http://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        // إزالة أي لاحقة معروفة
        for (String suffix : new String[]{"get.php", "player_api.php", "panel_api.php", "xmltv.php"}) {
            if (s.toLowerCase().endsWith(suffix)) {
                s = s.substring(0, s.length() - suffix.length());
                while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
            }
        }
        return s;
    }

    /** هل قيمة exp_date تعني "غير محدود/بلا انتهاء"؟ (null/فارغ/unlimited/never/0/-1) */
    public static boolean isUnlimitedExp(String raw) {
        if (raw == null) return true;
        String v = raw.trim();
        if (v.isEmpty()) return true;
        String l = v.toLowerCase(java.util.Locale.ROOT);
        if (l.equals("null") || l.equals("none") || l.equals("unlimited") || l.equals("never")
                || l.equals("lifetime") || l.equals("n/a") || l.equals("-") || l.equals("0") || l.equals("-1")) {
            return true;
        }
        // رقم صفري
        try { return Long.parseLong(v) == 0L; } catch (NumberFormatException ignored) { }
        return false;
    }

    /**
     * يحوّل exp_date إلى ميلي-ثانية Unix؛ يعيد -1 إن لا انتهاء/غير محدود/غير قابل للتحليل.
     * يدعم: Unix ثوانٍ (10 خانات)، Unix مللي (13 خانة)، أرقام نصية، وتواريخ نصية شائعة.
     */
    public static long parseExpDate(String raw) {
        if (isUnlimitedExp(raw)) return -1;
        String v = raw.trim();

        // أرقام: Unix ثوانٍ أو مللي
        try {
            long num = Long.parseLong(v);
            if (num <= 0) return -1;
            // 10 خانات ~= ثوانٍ؛ 13+ ~= مللي
            return num >= 1_000_000_000_000L ? num : num * 1000L;
        } catch (NumberFormatException ignored) { }

        // تواريخ نصية
        String[] formats = {
                "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd", "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd",
                "dd-MM-yyyy", "dd/MM/yyyy", "MM/dd/yyyy", "dd.MM.yyyy"
        };
        for (String f : formats) {
            try {
                java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(f, java.util.Locale.US);
                fmt.setLenient(false);
                java.util.Date d = fmt.parse(v);
                if (d != null) return d.getTime();
            } catch (java.text.ParseException ignored) { }
        }
        return -1; // غير قابل للتحليل
    }

    /** الأيام المتبقية حتى انتهاء الصلاحية؛ -1 إن لا انتهاء. */
    public static long daysRemaining(long expDateMillis, long nowMillis) {
        if (expDateMillis < 0) return -1;
        long diff = expDateMillis - nowMillis;
        if (diff <= 0) return diff / 86_400_000L;
        // Round up so an account expiring later today is not shown as 0 days.
        return (diff + 86_399_999L) / 86_400_000L;
    }

    // ---- أدوات داخلية ----

    private static String basePath(String path) {
        // مثال /iptv/get.php -> /iptv
        String p = path;
        int slash = p.lastIndexOf('/');
        if (slash <= 0) return "";
        String parent = p.substring(0, slash);
        if (parent.isEmpty() || parent.equals("/")) return "";
        return parent; // يبدأ بـ /
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> out = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return out;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) {
                out.put(decode(pair), "");
            } else {
                out.put(decode(pair.substring(0, eq)), pair.substring(eq + 1)); // نحتفظ بالخام ثم نفكّ لاحقاً
            }
        }
        return out;
    }

    private static String first(Map<String, String> params, String... keys) {
        for (String k : keys) {
            if (params.containsKey(k)) return params.get(k);
        }
        return null;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s == null ? "" : s;
        }
    }
}
