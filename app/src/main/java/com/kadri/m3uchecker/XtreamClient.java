package com.kadri.m3uchecker;

import com.kadri.m3uchecker.core.XtreamSupport;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * فحص سيرفر Xtream Codes القوي عبر player_api.php.
 * HTTP/HTTPS + تطبيع الرابط + مهلتان + إعادة توجيه يدوية 301/302 (http↔https)
 * + تحليل JSON دقيق + استخراج الصلاحية (exp_date: Unix أو نص أو غير محدود/0)
 * + الحالة + الاتصالات + server_info + أسباب فشل واضحة.
 */
public final class XtreamClient {

    private XtreamClient() { }

    private static final int MAX_REDIRECTS = 5;

    public static XtreamInfo query(String server, String username, String password, int timeoutMs) {
        XtreamInfo info = new XtreamInfo();
        String api;
        try {
            api = XtreamSupport.buildPlayerApiUrl(server, username, password);
        } catch (Exception e) {
            info.error = "invalid server: " + e.getMessage();
            return info;
        }

        String body;
        try {
            body = httpGetFollowRedirects(api, timeoutMs);
        } catch (Exception e) {
            info.error = failureReason(e);
            return info;
        }
        if (body == null || body.trim().isEmpty()) { info.error = "empty response"; return info; }

        // تحليل JSON
        final JSONObject root;
        try {
            root = new JSONObject(body);
        } catch (Exception e) {
            info.error = "invalid JSON: " + e.getMessage();
            return info;
        }

        JSONObject u = root.optJSONObject("user_info");
        if (u == null) {
            // بعض السيرفرات ترد بـ {"user_info":false} عند بيانات دخول خاطئة
            info.reached = true;
            info.authenticated = false;
            info.error = "user_info missing (invalid credentials?)";
            return info;
        }

        info.reached = true;
        // auth قد يكون رقماً أو نصاً أو bool
        info.authenticated = parseBool(u.opt("auth"), true);
        info.status = u.optString("status", "");
        info.maxConnections = str(u.opt("max_connections"));
        info.activeConnections = str(u.opt("active_cons"));
        info.isTrial = str(u.opt("is_trial"));

        // exp_date: Unix ثوانٍ/مللي أو نص تاريخ أو null/0/unlimited
        info.rawExpDate = u.isNull("exp_date") ? "" : u.optString("exp_date", "");
        long exp = XtreamSupport.parseExpDate(info.rawExpDate);
        info.expMillis = exp;
        info.noExpiry = XtreamSupport.isUnlimitedExp(info.rawExpDate);
        info.expiryUnknown = !info.noExpiry && exp < 0;

        // server_info
        JSONObject si = root.optJSONObject("server_info");
        if (si != null) {
            info.serverUrl = si.optString("url", si.optString("host", ""));
            info.serverPort = str(si.opt("port"));
            info.serverProtocol = si.optString("server_protocol", "");
            info.timezone = si.optString("timezone", "");
        }

        // سبب الفشل عند عدم النشاط
        if (!info.authenticated) info.error = "invalid credentials (auth!=1)";
        else if ("Expired".equalsIgnoreCase(info.status)) info.error = "account expired";
        else if ("Banned".equalsIgnoreCase(info.status)) info.error = "account banned";
        else if (!info.noExpiry && info.expMillis >= 0 && info.expMillis <= System.currentTimeMillis()) info.error = "account expired";

        return info;
    }

    // ---- HTTP مع إعادة توجيه يدوية ----

    private static String httpGetFollowRedirects(String url, int timeoutMs) throws Exception {
        String current = url;
        for (int r = 0; ; r++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "M3UChecker/1.2");
            conn.setRequestProperty("Accept", "application/json,*/*");
            conn.setInstanceFollowRedirects(false); // نعالج يدوياً (http↔https)
            try {
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.isEmpty()) throw new java.io.IOException("redirect without Location");
                    if (r >= MAX_REDIRECTS) throw new java.io.IOException("too many redirects");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
                String body = readAll(in);
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException("HTTP " + code + (body.isEmpty() ? "" : ": " + shortBody(body)));
                }
                return body;
            } finally { conn.disconnect(); }
        }
    }

    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    private static String readAll(InputStream in) throws java.io.IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) != -1) {
            if (out.size() + n > MAX_RESPONSE_BYTES) {
                in.close();
                throw new java.io.IOException("response too large");
            }
            out.write(buf, 0, n);
        }
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String shortBody(String b) { return b.length() > 200 ? b.substring(0, 200) : b; }

    private static boolean parseBool(Object o, boolean numericOneIsTrue) {
        if (o == null || o == org.json.JSONObject.NULL) return false;
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).intValue() == (numericOneIsTrue ? 1 : 0);
        String s = String.valueOf(o).trim();
        return s.equals("1") || s.equalsIgnoreCase("true") || s.equalsIgnoreCase("yes") || s.equalsIgnoreCase("on");
    }

    private static String str(Object o) {
        if (o == null || o == org.json.JSONObject.NULL) return "";
        return String.valueOf(o);
    }

    private static String failureReason(Exception e) {
        String c = e.getClass().getSimpleName();
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (e instanceof java.net.UnknownHostException) return "unknown host: " + m;
        if (e instanceof java.net.SocketTimeoutException) return "timeout: " + m;
        if (e instanceof java.net.ConnectException) return "connect failed: " + m;
        if (e instanceof javax.net.ssl.SSLException) return "SSL error: " + m;
        if (c.contains("IOException") && m.startsWith("HTTP ")) return m; // HTTP status
        return c + ": " + m;
    }
}
