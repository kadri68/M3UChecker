package com.kadri.m3uchecker.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.net.SocketTimeoutException;
import java.util.Locale;

/**
 * فاحص روابط البث. الفحص يتم على مستوى HTTP/HTTPS:
 * يُرسل طلب GET (مع ترويسة Range لتقليل البيانات)، يتبع إعادة التوجيه،
 * ويُصنّف الرابط "يعمل" إذا وصل رد برمز حالة 2xx ضمن المهلة.
 *
 * ملاحظة مهمة: "يعمل" تعني أن الخادم يستجيب بنجاح عبر HTTP، وليس ضمان
 * أن المشغّل سيفكّ ترميز الفيديو/الصوت. بروتوكولات غير HTTP/HTTPS
 * (rtmp، rtsp، udp، mms...) تُصنّف {@link StreamStatus#UNSUPPORTED}.
 */
public final class StreamChecker {

    public static final int DEFAULT_TIMEOUT_MS = 8000;
    private static final int MAX_REDIRECTS = 5;
    private static final int PROBE_READ_LIMIT = 64 * 1024; // بايتات تُقرأ للتحقق أن الجسم يتدفق
    private static final String USER_AGENT = "M3UChecker/1.2 (Android)";

    public StreamChecker() { }

    public CheckResult check(String url) {
        return check(url, DEFAULT_TIMEOUT_MS);
    }

    public CheckResult check(String url, int timeoutMs) {
        long start = System.nanoTime();
        // timeoutMs is an overall budget for the whole check, including
        // redirects and reading the probe body, not a fresh budget per hop.
        long deadlineNanos = start + Math.max(1, timeoutMs) * 1_000_000L;

        if (url == null || url.trim().isEmpty()) {
            return result(StreamStatus.BROKEN, -1, url, start, "رابط فارغ");
        }
        url = url.trim();

        String scheme = extractScheme(url);
        if (scheme == null || !(scheme.equals("http") || scheme.equals("https"))) {
            return result(StreamStatus.UNSUPPORTED, -1, url, start,
                    "بروتوكول غير مدعوم للفحص: " + (scheme == null ? "غير معروف" : scheme));
        }

        String current = url;
        boolean useRange = true;

        for (int redirect = 0; ; redirect++) {
            HttpURLConnection conn = null;
            try {
                int remainingMs = remainingMs(deadlineNanos);
                if (remainingMs <= 0) {
                    return result(StreamStatus.BROKEN, -1, current, start,
                            "انتهت المهلة الإجمالية (" + timeoutMs + " مللي ثانية)");
                }
                URL u = new URL(current);
                conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(remainingMs);
                conn.setReadTimeout(remainingMs);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept", "*/*");
                if (useRange) {
                    conn.setRequestProperty("Range", "bytes=0-1");
                }

                int code = conn.getResponseCode();

                // بعض الخوادم لا تدعم Range وترد 416؛ أعد المحاولة بلا Range
                if (code == 416 && useRange) {
                    useRange = false;
                    disconnectQuietly(conn);
                    redirect--; // لا تُحسب هذه المحاولة كإعادة توجيه
                    continue;
                }

                if (isRedirect(code)) {
                    String location = conn.getHeaderField("Location");
                    disconnectQuietly(conn);
                    if (location == null || location.isEmpty()) {
                        return result(StreamStatus.BROKEN, code, current, start,
                                "إعادة توجيه بدون ترويسة Location");
                    }
                    if (redirect >= MAX_REDIRECTS) {
                        return result(StreamStatus.BROKEN, code, current, start,
                                "تجاوز الحد الأقصى لإعادة التوجيه (" + MAX_REDIRECTS + ")");
                    }
                    current = resolveLocation(current, location);
                    String newScheme = extractScheme(current);
                    if (newScheme == null || !(newScheme.equals("http") || newScheme.equals("https"))) {
                        return result(StreamStatus.UNSUPPORTED, code, current, start,
                                "إعادة توجيه إلى بروتوكول غير مدعوم: " + newScheme);
                    }
                    continue;
                }

                if (code >= 200 && code < 300) {
                    Probe probe = probeBody(conn, deadlineNanos);
                    if (probe.bytesRead <= 0) {
                        return result(StreamStatus.BROKEN, code, current, start,
                                "رد ناجح لكنه فارغ (رمز " + code + ")");
                    }
                    if (probe.looksLikeHtmlErrorPage()) {
                        return result(StreamStatus.BROKEN, code, current, start,
                                "رد HTML وليس بثاً (رمز " + code + ")");
                    }
                    return result(StreamStatus.WORKING, code, current, start,
                            "يستجيب بنجاح (رمز " + code + "، قُرئ " + probe.bytesRead + " بايت)");
                }

                return result(StreamStatus.BROKEN, code, current, start,
                        "رمز حالة غير ناجح: " + code + reasonPhrase(code));

            } catch (SocketTimeoutException e) {
                return result(StreamStatus.BROKEN, -1, current, start, "انتهت المهلة (" + timeoutMs + " مللي ثانية)");
            } catch (UnknownHostException e) {
                return result(StreamStatus.BROKEN, -1, current, start, "تعذّر العثور على المضيف: " + e.getMessage());
            } catch (IOException e) {
                return result(StreamStatus.BROKEN, -1, current, start,
                        e.getClass().getSimpleName() + ": " + nullSafe(e.getMessage()));
            } catch (Exception e) {
                return result(StreamStatus.BROKEN, -1, current, start,
                        e.getClass().getSimpleName() + ": " + nullSafe(e.getMessage()));
            } finally {
                disconnectQuietly(conn);
            }
        }
    }

    private static int remainingMs(long deadlineNanos) {
        long remaining = deadlineNanos - System.nanoTime();
        if (remaining <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, remaining / 1_000_000L));
    }

    /** يقرأ بعض البايتات للتحقق أن الجسم يتدفق فعلاً، ضمن المهلة الإجمالية. */
    private static Probe probeBody(HttpURLConnection conn, long deadlineNanos) {
        Probe probe = new Probe();
        try {
            int remaining = remainingMs(deadlineNanos);
            if (remaining > 0) conn.setReadTimeout(remaining);
            InputStream in = conn.getInputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while (probe.bytesRead < PROBE_READ_LIMIT
                        && remainingMs(deadlineNanos) > 0
                        && (n = in.read(buf, 0,
                                (int) Math.min(buf.length, PROBE_READ_LIMIT - probe.bytesRead))) != -1) {
                    if (probe.headLength < probe.head.length) {
                        int copy = Math.min(n, probe.head.length - probe.headLength);
                        System.arraycopy(buf, 0, probe.head, probe.headLength, copy);
                        probe.headLength += copy;
                    }
                    probe.bytesRead += n;
                    // The first body chunk is enough to prove data is flowing
                    // and to recognise an HTML error page. Waiting for more
                    // would penalise slow live streams for no extra signal.
                    if (probe.bytesRead > 0) break;
                }
                in.close();
            }
        } catch (IOException ignored) {
            // Keep whatever was read; the caller decides based on byte count.
        }
        return probe;
    }

    private static final class Probe {
        long bytesRead;
        final byte[] head = new byte[512];
        int headLength;

        boolean looksLikeHtmlErrorPage() {
            String text = new String(head, 0, headLength, java.nio.charset.StandardCharsets.UTF_8)
                    .trim().toLowerCase(Locale.ROOT);
            if (text.startsWith("#extm3u")) return false;
            return text.startsWith("<!doctype html") || text.startsWith("<html");
        }
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303 || code == 307 || code == 308;
    }

    private static String resolveLocation(String currentUrl, String location) {
        try {
            return new URI(currentUrl).resolve(location.trim()).toString();
        } catch (Exception e) {
            return location.trim();
        }
    }

    /** استخراج البروتوكول (scheme) من الرابط أو null. */
    private static String extractScheme(String url) {
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            return scheme == null ? null : scheme.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            // محاولة يدوية للروابط غير المتوافقة مع URI
            int idx = url.indexOf(':');
            if (idx > 0) {
                String s = url.substring(0, idx).trim().toLowerCase(Locale.ROOT);
                if (s.matches("[a-z][a-z0-9+.-]*")) {
                    return s;
                }
            }
            return null;
        }
    }

    private static String reasonPhrase(int code) {
        switch (code) {
            case 400: return " (طلب غير صالح)";
            case 401: return " (يتطلب مصادقة)";
            case 403: return " (ممنوع)";
            case 404: return " (غير موجود)";
            case 405: return " (طريقة غير مسموحة)";
            case 408: return " (انتهت مهلة الطلب)";
            case 410: return " (أُزيل نهائياً)";
            case 429: return " (تجاوز حد الطلبات)";
            case 500: return " (خطأ خادم داخلي)";
            case 502: return " (بوابة خاطئة)";
            case 503: return " (الخدمة غير متاحة)";
            case 504: return " (انتهت مهلة البوابة)";
            default: return "";
        }
    }

    private static CheckResult result(StreamStatus status, int httpCode, String url,
                                      long startNanos, String message) {
        long elapsed = (System.nanoTime() - startNanos) / 1_000_000L;
        return new CheckResult(status, httpCode, url, elapsed, message);
    }

    private static String nullSafe(String s) { return s == null ? "" : s; }

    private static void disconnectQuietly(HttpURLConnection conn) {
        if (conn != null) {
            try { conn.disconnect(); } catch (Exception ignored) { }
        }
    }
}
