package com.kadri.m3uchecker;

import com.kadri.m3uchecker.core.XtreamSupport;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** يستعلم player_api.php ويستخرج بيانات الحساب (الحالة + الانتهاء + الاتصالات). */
public final class XtreamClient {

    private XtreamClient() { }

    public static XtreamInfo query(String server, String username, String password, int timeoutMs) {
        XtreamInfo info = new XtreamInfo();
        try {
            String api = XtreamSupport.buildPlayerApiUrl(server, username, password);
            String body = httpGet(api, timeoutMs);
            if (body == null || body.trim().isEmpty()) { info.error = "empty"; return info; }
            JSONObject root = new JSONObject(body);
            JSONObject u = root.optJSONObject("user_info");
            if (u == null) { info.error = "no user_info"; return info; }

            info.reached = true;
            info.authenticated = u.optInt("auth", 0) == 1;
            info.status = u.optString("status", "");
            info.maxConnections = u.optString("max_connections", "");
            info.activeConnections = u.optString("active_cons", "");

            String expRaw = u.optString("exp_date", "");
            if (expRaw != null && !expRaw.isEmpty() && !"null".equalsIgnoreCase(expRaw)) {
                try { info.expMillis = Long.parseLong(expRaw.trim()) * 1000L; } catch (NumberFormatException ignored) { }
            }
        } catch (Exception e) {
            info.error = e.getClass().getSimpleName() + ": " + (e.getMessage() == null ? "" : e.getMessage());
        }
        return info;
    }

    private static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "M3UChecker/1.0");
        conn.setInstanceFollowRedirects(true);
        try {
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { conn.disconnect(); }
    }
}
