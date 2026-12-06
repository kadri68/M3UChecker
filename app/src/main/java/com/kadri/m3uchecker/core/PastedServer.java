package com.kadri.m3uchecker.core;

/** مصدر/سيرفر مستخرَج من نص ملصق. */
public final class PastedServer {
    public final PastedType type;
    public final String server;   // لـXtream
    public final String username; // لـXtream
    public final String password; // لـXtream
    public final String url;      // لـM3U/STREAM
    public final String raw;      // النص الأصلي المطابق

    public PastedServer(PastedType type, String server, String username, String password, String url, String raw) {
        this.type = type; this.server = server; this.username = username; this.password = password; this.url = url; this.raw = raw;
    }

    public String key() {
        switch (type) {
            case XTREAM: return "X|" + n(server) + "|" + n(username) + "|" + n(password);
            case M3U_URL: return "M|" + n(url);
            default: return "S|" + n(url);
        }
    }
    private static String n(String s) { return s == null ? "" : s.trim(); }

    public String displayName() {
        switch (type) {
            case XTREAM: return server + (username != null && !username.isEmpty() ? "  (" + username + ")" : "");
            case M3U_URL: return url;
            default: return url;
        }
    }
}
