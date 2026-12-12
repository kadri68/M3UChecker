package com.kadri.m3uchecker;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.kadri.m3uchecker.core.ExportNames;
import com.kadri.m3uchecker.core.LatinDigits;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.M3uParser;
import com.kadri.m3uchecker.core.PastedServer;
import com.kadri.m3uchecker.core.PastedType;
import com.kadri.m3uchecker.core.QrCode;
import com.kadri.m3uchecker.core.SmartPasteAnalyzer;
import com.kadri.m3uchecker.core.StreamChecker;
import com.kadri.m3uchecker.core.StreamStatus;
import com.kadri.m3uchecker.core.XtreamSupport;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** لصق ذكي + فحص متعدد: يستخرج عدة سيرفرات/حسابات ويفحصها واحداً تلو الآخر. */
public class SmartPasteActivity extends BaseActivity {

    private static final int REQ_SAVE_QR = 11;
    private static final int REQ_DOWNLOAD_M3U = 12;
    private static final int REQ_SAVE_TXT = 13;
    private static final int MAX_PLAYLIST_BYTES = 20 * 1024 * 1024;

    private EditText etBlob;
    private TextView tvCounts;
    private ProgressBar progress;
    private LinearLayout listResults;
    private final List<ResultItem> results = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger checked = new AtomicInteger(0);
    private final AtomicInteger working = new AtomicInteger(0);
    private final AtomicInteger broken = new AtomicInteger(0);
    private volatile boolean scanning = false;
    private final AtomicInteger scanGeneration = new AtomicInteger(0);

    private Bitmap pendingQrBitmap;
    private String pendingDownloadUrl;
    private String pendingTxtContent;

    /** نتيجة فحص مصدر واحد، مع رابط القائمة إن كان يعمل. */
    private static final class ResultItem {
        final String text;
        final PastedServer src;
        final boolean isWorking;
        final String link; // رابط M3U/البث القابل للنسخ والتشغيل، أو null

        ResultItem(String text, PastedServer src, boolean isWorking, String link) {
            this.text = text;
            this.src = src;
            this.isWorking = isWorking;
            this.link = link;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_smart_paste);

        etBlob = findViewById(R.id.etBlob);
        tvCounts = findViewById(R.id.tvCounts);
        progress = findViewById(R.id.progressBlob);
        listResults = findViewById(R.id.listResults);

        Button paste = findViewById(R.id.btnPasteBlob);
        Button clear = findViewById(R.id.btnClearBlob);
        Button scan = findViewById(R.id.btnScanBlob);

        paste.setOnClickListener(v -> pasteClipboard());
        clear.setOnClickListener(v -> {
            scanGeneration.incrementAndGet();
            scanning = false;
            etBlob.setText("");
            clearResults();
        });
        scan.setOnClickListener(v -> scanBlob());
        findViewById(R.id.btnSaveWorkingTxt).setOnClickListener(v -> saveWorkingTxt());
    }

    private void pasteClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (t != null) etBlob.setText(t);
        }
    }

    private void clearResults() {
        results.clear(); renderResults();
        checked.set(0); working.set(0); broken.set(0);
        progress.setProgress(0); progress.setMax(100); tvCounts.setText("");
    }

    @Override
    protected void onDestroy() {
        scanGeneration.incrementAndGet();
        scanning = false;
        super.onDestroy();
    }

    private void scanBlob() {
        if (scanning) return;
        final int generation = scanGeneration.incrementAndGet();
        final List<PastedServer> sources = SmartPasteAnalyzer.extract(etBlob.getText().toString());
        clearResults();
        if (sources.isEmpty()) { toast(getString(R.string.msg_no_entries)); return; }

        scanning = true;
        progress.setMax(sources.size());
        final int timeout = Prefs.timeoutMs(this);
        final int parallel = Prefs.parallelism(this); // (الفحص متسلسل حالياً للوضوح، الحد يُستخدم للبث داخل M3U)

        new Thread(() -> {
            for (PastedServer src : sources) {
                ResultItem item;
                try { item = checkSource(src, timeout, parallel); }
                catch (Throwable t) {
                    broken.incrementAndGet();
                    item = new ResultItem(header(src) + "\n❌ " + t, src, false, null);
                }
                if (generation != scanGeneration.get()) return;
                final ResultItem finalItem = item;
                checked.incrementAndGet();
                main.post(() -> {
                    if (generation != scanGeneration.get()) return;
                    results.add(finalItem);
                    renderResults();
                    updateCounts(sources.size());
                });
            }
            if (generation != scanGeneration.get()) return;
            scanning = false;
            main.post(() -> {
                if (generation == scanGeneration.get()) updateCounts(sources.size());
            });
        }).start();
    }

    private ResultItem checkSource(PastedServer src, int timeout, int parallel) throws Exception {
        StringBuilder sb = new StringBuilder(header(src)).append("\n");
        boolean isWorking = false;
        String link = null;
        switch (src.type) {
            case XTREAM: {
                XtreamInfo info = XtreamClient.query(src.server, src.username, src.password, timeout);
                if (!info.reached) { broken.incrementAndGet(); sb.append("❌ ").append(getString(R.string.xtream_failed)).append(info.error); break; }
                boolean active = info.active();
                sb.append(active ? "✅ " : "❌ ").append(getString(R.string.xtream_status)).append(": ")
                        .append(info.status.isEmpty() ? getString(R.string.xtream_unknown) : LatinDigits.normalize(info.status)).append("\n");
                if (info.expiryUnknown) {
                    sb.append(getString(R.string.xtream_expiry)).append(": ")
                            .append(getString(R.string.xtream_unknown));
                } else if (info.noExpiry || info.expMillis < 0) {
                    sb.append(getString(R.string.xtream_no_expiry));
                } else {
                    DateFormat fmt = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault());
                    sb.append(getString(R.string.xtream_expiry)).append(": ").append(LatinDigits.normalize(fmt.format(new Date(info.expMillis))));
                    long now = System.currentTimeMillis();
                    if (info.expMillis <= now) sb.append(" • ").append(getString(R.string.xtream_expired));
                    else sb.append(" • ").append(getString(R.string.xtream_days_left, XtreamSupport.daysRemaining(info.expMillis, now)));
                }
                sb.append("\n").append(getString(R.string.xtream_max_conn, info.maxConnections.isEmpty() ? "?" : LatinDigits.normalize(info.maxConnections)))
                        .append("   ").append(getString(R.string.xtream_active_conn, info.activeConnections.isEmpty() ? "?" : LatinDigits.normalize(info.activeConnections)));
                if (active) {
                    working.incrementAndGet();
                    isWorking = true;
                    link = XtreamSupport.buildM3uUrl(src.server, src.username, src.password);
                } else broken.incrementAndGet();
                break;
            }
            case M3U_URL: {
                String text = httpGet(src.url, timeout);
                List<M3uEntry> entries = M3uParser.parse(text, src.url);
                int total = entries.size();
                int active = countActive(entries, timeout, parallel);
                sb.append("✅ ").append(getString(R.string.smartpaste_channels, total)).append("\n")
                        .append(getString(R.string.smartpaste_active_channels, active)).append(" / ").append(total);
                if (total > 0 && active > 0) { working.incrementAndGet(); isWorking = true; link = src.url; }
                else broken.incrementAndGet();
                break;
            }
            default: { // STREAM_URL
                com.kadri.m3uchecker.core.CheckResult r = new StreamChecker().check(src.url, timeout);
                if (r.getStatus() == StreamStatus.WORKING) {
                    working.incrementAndGet();
                    isWorking = true;
                    link = src.url;
                    sb.append("✅ ").append(getString(R.string.status_working));
                }
                else if (r.getStatus() == StreamStatus.UNSUPPORTED) { sb.append("⚠️ ").append(getString(R.string.status_unsupported)); }
                else { broken.incrementAndGet(); sb.append("❌ ").append(getString(R.string.status_broken)); }
                if (r.getHttpCode() > 0) sb.append(" • ").append(r.getHttpCode());
                sb.append(" • ").append(r.getElapsedMillis()).append(" ms");
            }
        }
        return new ResultItem(sb.toString(), src, isWorking, link);
    }

    /** عدد القنوات الفعالة داخل قائمة M3U. */
    private int countActive(List<M3uEntry> entries, int timeout, int parallel) {
        int max = Math.max(1, parallel);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(Math.min(max, Math.max(1, entries.size())));
        java.util.concurrent.atomic.AtomicInteger count = new AtomicInteger(0);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (M3uEntry e : entries) {
            futures.add(pool.submit(() -> {
                try {
                    if (new StreamChecker().check(e.getUrl(), timeout).getStatus() == StreamStatus.WORKING) count.incrementAndGet();
                } catch (Throwable ignored) { }
            }));
        }
        pool.shutdown();
        try {
            while (!pool.awaitTermination(1, java.util.concurrent.TimeUnit.HOURS)) {
                // Large playlists may legitimately take longer than a fixed cap.
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return count.get();
    }

    private String header(PastedServer src) {
        String type = src.type == PastedType.XTREAM ? "Xtream" : src.type == PastedType.M3U_URL ? "M3U" : "STREAM";
        return "[" + type + "] " + LatinDigits.normalize(src.displayName());
    }

    /** نتائج منظمة داخل حاوية قابلة للتمرير، مع أزرار إجراءات أسفل كل رابط يعمل. */
    private void renderResults() {
        if (listResults == null) return;
        listResults.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (10 * density);
        for (ResultItem item : results) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(getColor(R.color.surface));
            card.setPadding(pad, pad, pad, pad);

            TextView tv = new TextView(this);
            tv.setText(item.text);
            tv.setTextColor(getColor(R.color.text_primary));
            tv.setTextSize(13);
            card.addView(tv);

            if (item.isWorking && item.link != null) {
                card.addView(actionRow(item, true));
                card.addView(actionRow(item, false));
            }
            listResults.addView(card);

            View divider = new View(this);
            divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
            divider.setBackgroundColor(getColor(R.color.divider));
            listResults.addView(divider);
        }
        applyFontFamily(listResults, Prefs.fontFamily(this));
    }

    /** صف أزرار: الأول نسخ+QR، والثاني تشغيل+تحميل M3U. */
    private LinearLayout actionRow(ResultItem item, boolean firstRow) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int top = (int) (6 * getResources().getDisplayMetrics().density);
        row.setPadding(0, top, 0, 0);
        if (firstRow) {
            row.addView(actionButton(R.string.btn_copy_link, v -> copyLink(item.link)));
            row.addView(actionButton(R.string.btn_save_qr, v -> saveQr(item)));
        } else {
            row.addView(actionButton(R.string.btn_play_server, v -> playLink(item.link)));
            if (item.src.type != PastedType.STREAM_URL) {
                row.addView(actionButton(R.string.btn_download_m3u, v -> downloadM3u(item)));
            }
        }
        return row;
    }

    private Button actionButton(int textRes, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(textRes);
        b.setTextSize(12);
        b.setTextColor(getColor(R.color.primary));
        b.setBackgroundResource(R.drawable.btn_secondary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int margin = (int) (3 * getResources().getDisplayMetrics().density);
        lp.setMarginStart(margin);
        lp.setMarginEnd(margin);
        b.setLayoutParams(lp);
        b.setOnClickListener(listener);
        return b;
    }

    // ---------- إجراءات الرابط الشغال ----------

    private void copyLink(String link) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("playlist", link));
            toast(getString(R.string.msg_link_copied));
        }
    }

    private void saveQr(ResultItem item) {
        try {
            pendingQrBitmap = renderQrBitmap(item.link);
        } catch (Throwable t) {
            toast(getString(R.string.msg_qr_error));
            return;
        }
        String base = item.src.type == PastedType.XTREAM
                ? ExportNames.safeFileBase(item.src.username, "xtream") : "playlist";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/png");
        intent.putExtra(Intent.EXTRA_TITLE, "QR_" + base + ".png");
        try { startActivityForResult(intent, REQ_SAVE_QR); }
        catch (Exception e) { toast(getString(R.string.msg_qr_error)); }
    }

    /** رسم رمز QR محلياً بالكامل، دون إرسال الرابط (وفيه كلمة المرور) لأي خدمة خارجية. */
    private static Bitmap renderQrBitmap(String text) {
        QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int quiet = 4;
        int modules = qr.size + quiet * 2;
        int scale = Math.max(8, 720 / modules);
        Bitmap bitmap = Bitmap.createBitmap(modules * scale, modules * scale, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        for (int y = 0; y < qr.size; y++) {
            for (int x = 0; x < qr.size; x++) {
                if (!qr.getModule(x, y)) continue;
                int left = (x + quiet) * scale;
                int top = (y + quiet) * scale;
                for (int dy = 0; dy < scale; dy++) {
                    for (int dx = 0; dx < scale; dx++) {
                        bitmap.setPixel(left + dx, top + dy, Color.BLACK);
                    }
                }
            }
        }
        return bitmap;
    }

    private void playLink(String link) {
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(Uri.parse(link), "audio/x-mpegurl");
        try {
            startActivity(Intent.createChooser(view, getString(R.string.btn_play_server)));
            return;
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (Exception e) {
            toast(getString(R.string.msg_no_player));
        }
    }

    private void downloadM3u(ResultItem item) {
        pendingDownloadUrl = item.link;
        String base = item.src.type == PastedType.XTREAM
                ? ExportNames.safeFileBase(item.src.username, "playlist") : "playlist";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/x-mpegurl");
        intent.putExtra(Intent.EXTRA_TITLE, base + ".m3u");
        try { startActivityForResult(intent, REQ_DOWNLOAD_M3U); }
        catch (Exception e) { toast(getString(R.string.msg_export_error)); }
    }

    /** حفظ روابط كل الشغال في ملف TXT باسم Playlists مع تاريخ ووقت اليوم. */
    private void saveWorkingTxt() {
        StringBuilder sb = new StringBuilder();
        for (ResultItem item : results) {
            if (item.isWorking && item.link != null) sb.append(item.link).append("\n");
        }
        if (sb.length() == 0) { toast(getString(R.string.msg_no_working)); return; }
        pendingTxtContent = sb.toString();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, ExportNames.playlistsTxtFileName(System.currentTimeMillis()));
        try { startActivityForResult(intent, REQ_SAVE_TXT); }
        catch (Exception e) { toast(getString(R.string.msg_export_error)); }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_SAVE_QR && pendingQrBitmap != null) {
            Bitmap bitmap = pendingQrBitmap;
            pendingQrBitmap = null;
            new Thread(() -> {
                boolean ok = writeBytes(uri, pngBytes(bitmap));
                main.post(() -> toast(getString(ok ? R.string.msg_qr_saved : R.string.msg_qr_error)));
            }).start();
        } else if (requestCode == REQ_DOWNLOAD_M3U && pendingDownloadUrl != null) {
            String url = pendingDownloadUrl;
            pendingDownloadUrl = null;
            toast(getString(R.string.msg_downloading));
            new Thread(() -> {
                boolean ok;
                try { ok = writeBytes(uri, httpGetBytes(url, Prefs.timeoutMs(this))); }
                catch (Exception e) { ok = false; }
                boolean success = ok;
                main.post(() -> toast(getString(success ? R.string.msg_m3u_saved : R.string.msg_export_error)));
            }).start();
        } else if (requestCode == REQ_SAVE_TXT && pendingTxtContent != null) {
            String content = pendingTxtContent;
            pendingTxtContent = null;
            new Thread(() -> {
                boolean ok = writeBytes(uri, content.getBytes(StandardCharsets.UTF_8));
                main.post(() -> toast(getString(ok ? R.string.msg_txt_saved : R.string.msg_export_error)));
            }).start();
        }
    }

    private boolean writeBytes(Uri uri, byte[] bytes) {
        if (bytes == null) return false;
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) return false;
            out.write(bytes);
            out.flush();
            return true;
        } catch (Exception e) { return false; }
    }

    private static byte[] pngBytes(Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        return bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) ? out.toByteArray() : null;
    }

    private void updateCounts(int total) {
        progress.setProgress(checked.get());
        tvCounts.setText(getString(R.string.smartpaste_counts, checked.get(), total, working.get(), broken.get()));
    }

    private static String httpGet(String url, int timeoutMs) throws Exception {
        byte[] b = httpGetBytes(url, timeoutMs);
        int off = (b.length >= 3 && (b[0] & 0xFF) == 0xEF
                && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) ? 3 : 0;
        return new String(b, off, b.length - off, StandardCharsets.UTF_8);
    }

    private static byte[] httpGetBytes(String url, int timeoutMs) throws Exception {
        String current = url;
        for (int redirect = 0; ; redirect++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "M3UChecker/1.2");
            conn.setInstanceFollowRedirects(false);
            try {
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        throw new java.io.IOException("redirect without Location");
                    }
                    if (redirect >= 5) throw new java.io.IOException("too many redirects");
                    current = new URL(new URL(current), location).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code);
                try (InputStream in = conn.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (out.size() + n > MAX_PLAYLIST_BYTES) {
                            throw new java.io.IOException("playlist too large");
                        }
                        out.write(buf, 0, n);
                    }
                    return out.toByteArray();
                }
            } finally { conn.disconnect(); }
        }
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
}
