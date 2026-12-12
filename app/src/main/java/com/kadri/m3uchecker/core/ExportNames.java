package com.kadri.m3uchecker.core;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** أسماء ملفات التصدير، دائماً بأرقام لاتينية. */
public final class ExportNames {

    private ExportNames() { }

    /** مثال: Playlists_2026-12-12_07-30.txt */
    public static String playlistsTxtFileName(long millis) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US);
        return "Playlists_" + fmt.format(new Date(millis)) + ".txt";
    }

    /** اسم ملف آمن من اسم مستخدم/سيرفر: أحرف وأرقام وشرطات فقط. */
    public static String safeFileBase(String raw, String fallback) {
        if (raw == null) return fallback;
        String cleaned = LatinDigits.normalize(raw).trim()
                .replaceAll("[^A-Za-z0-9._-]+", "_")
                .replaceAll("^_+|_+$", "");
        return cleaned.isEmpty() ? fallback : cleaned;
    }
}
