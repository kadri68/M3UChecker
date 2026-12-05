package com.kadri.m3uchecker.core;

import java.util.List;

/** تصدير قائمة M3U مُصفّاة. */
public final class PlaylistExporter {

    private PlaylistExporter() { }

    /**
     * يبني نص M3U جديداً يحتوي فقط العناصر المطلوبة، مع الحفاظ على
     * سطور #EXTINF الأصلية والوسوم الإضافية والرابط الأصلي.
     */
    public static String buildM3u(List<M3uEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("#EXTM3U").append("\n");
        for (M3uEntry e : entries) {
            for (String tag : e.getExtraTags()) {
                sb.append(tag).append("\n");
            }
            if (e.getRawExtInf() != null && !e.getRawExtInf().isEmpty()) {
                sb.append(e.getRawExtInf()).append("\n");
            } else {
                // إعادة بناء سطر EXTINF بسيط
                sb.append("#EXTINF:").append(formatDuration(e.getDurationSeconds()));
                for (java.util.Map.Entry<String, String> attr : e.getAttributes().entrySet()) {
                    sb.append(' ').append(attr.getKey()).append("=\"").append(attr.getValue()).append('"');
                }
                sb.append(',').append(e.getTitle()).append("\n");
            }
            String url = !e.getOriginalUrl().isEmpty() ? e.getOriginalUrl() : e.getUrl();
            sb.append(url).append("\n");
        }
        return sb.toString();
    }

    private static String formatDuration(double d) {
        if (d < 0) return "-1";
        if (d == Math.floor(d)) return Long.toString((long) d);
        return Double.toString(d);
    }
}
