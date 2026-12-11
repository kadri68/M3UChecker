package com.kadri.m3uchecker;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.M3uParser;
import com.kadri.m3uchecker.core.PastedServer;
import com.kadri.m3uchecker.core.PastedType;
import com.kadri.m3uchecker.core.SmartPasteAnalyzer;
import com.kadri.m3uchecker.core.StreamChecker;
import com.kadri.m3uchecker.core.StreamStatus;
import com.kadri.m3uchecker.core.XtreamSupport;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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

    private EditText etBlob;
    private TextView tvCounts;
    private ProgressBar progress;
    private LinearLayout listResults;
    private final List<String> results = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger checked = new AtomicInteger(0);
    private final AtomicInteger working = new AtomicInteger(0);
    private final AtomicInteger broken = new AtomicInteger(0);
    private volatile boolean scanning = false;
    private final AtomicInteger scanGeneration = new AtomicInteger(0);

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
                String summary;
                try { summary = checkSource(src, timeout, parallel); }
                catch (Throwable t) { summary = header(src) + "\n❌ " + t; broken.incrementAndGet(); }
                if (generation != scanGeneration.get()) return;
                final String finalSummary = summary;
                checked.incrementAndGet();
                main.post(() -> {
                    if (generation != scanGeneration.get()) return;
                    results.add(finalSummary);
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

    private String checkSource(PastedServer src, int timeout, int parallel) throws Exception {
        StringBuilder sb = new StringBuilder(header(src)).append("\n");
        switch (src.type) {
            case XTREAM: {
                XtreamInfo info = XtreamClient.query(src.server, src.username, src.password, timeout);
                if (!info.reached) { broken.incrementAndGet(); sb.append("❌ ").append(getString(R.string.xtream_failed)).append(info.error); break; }
                boolean active = info.active();
                sb.append(active ? "✅ " : "❌ ").append(getString(R.string.xtream_status)).append(": ")
                        .append(info.status.isEmpty() ? getString(R.string.xtream_unknown) : info.status).append("\n");
                if (info.expiryUnknown) {
                    sb.append(getString(R.string.xtream_expiry)).append(": ")
                            .append(getString(R.string.xtream_unknown));
                } else if (info.noExpiry || info.expMillis < 0) {
                    sb.append(getString(R.string.xtream_no_expiry));
                } else {
                    DateFormat fmt = DateFormat.getDateInstance(DateFormat.MEDIUM);
                    sb.append(getString(R.string.xtream_expiry)).append(": ").append(fmt.format(new Date(info.expMillis)));
                    long now = System.currentTimeMillis();
                    if (info.expMillis <= now) sb.append(" • ").append(getString(R.string.xtream_expired));
                    else sb.append(" • ").append(getString(R.string.xtream_days_left, XtreamSupport.daysRemaining(info.expMillis, now)));
                }
                sb.append("\n").append(getString(R.string.xtream_max_conn, info.maxConnections.isEmpty() ? "?" : info.maxConnections))
                        .append("   ").append(getString(R.string.xtream_active_conn, info.activeConnections.isEmpty() ? "?" : info.activeConnections));
                if (active) working.incrementAndGet(); else broken.incrementAndGet();
                break;
            }
            case M3U_URL: {
                String text = httpGet(src.url, timeout);
                List<M3uEntry> entries = M3uParser.parse(text, src.url);
                int total = entries.size();
                int active = countActive(entries, timeout, parallel);
                sb.append("✅ ").append(getString(R.string.smartpaste_channels, total)).append("\n")
                        .append(getString(R.string.smartpaste_active_channels, active)).append(" / ").append(total);
                if (total > 0 && active > 0) working.incrementAndGet(); else broken.incrementAndGet();
                break;
            }
            default: { // STREAM_URL
                com.kadri.m3uchecker.core.CheckResult r = new StreamChecker().check(src.url, timeout);
                if (r.getStatus() == StreamStatus.WORKING) { working.incrementAndGet(); sb.append("✅ ").append(getString(R.string.status_working)); }
                else if (r.getStatus() == StreamStatus.UNSUPPORTED) { sb.append("⚠️ ").append(getString(R.string.status_unsupported)); }
                else { broken.incrementAndGet(); sb.append("❌ ").append(getString(R.string.status_broken)); }
                if (r.getHttpCode() > 0) sb.append(" • ").append(r.getHttpCode());
                sb.append(" • ").append(r.getElapsedMillis()).append(" ms");
            }
        }
        return sb.toString();
    }

    /** عدد القنوات الفعالة داخل قائمة M3U. */
    private int countActive(List<M3uEntry> entries, int timeout, int parallel) {
        int active = 0;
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
        return "[" + type + "] " + src.displayName();
    }

    /** نتائج منظمة داخل حاوية قابلة للتمرير. */
    private void renderResults() {
        if (listResults == null) return;
        listResults.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (String r : results) {
            TextView tv = new TextView(this);
            tv.setText(r);
            tv.setTextColor(getColor(R.color.text_primary));
            tv.setTextSize(13);
            int pad = (int) (10 * getResources().getDisplayMetrics().density);
            tv.setPadding(pad, pad, pad, pad);
            tv.setBackgroundColor(getColor(R.color.surface));
            View divider = new View(this);
            divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
            divider.setBackgroundColor(getColor(R.color.divider));
            listResults.addView(tv);
            listResults.addView(divider);
        }
    }

    private void updateCounts(int total) {
        progress.setProgress(checked.get());
        tvCounts.setText(getString(R.string.smartpaste_counts, checked.get(), total, working.get(), broken.get()));
    }

    private static final int MAX_PLAYLIST_BYTES = 20 * 1024 * 1024;

    private static String httpGet(String url, int timeoutMs) throws Exception {
        String current = url;
        for (int redirect = 0; ; redirect++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "M3UChecker/1.1");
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
                    byte[] b = out.toByteArray();
                    int off = (b.length >= 3 && (b[0] & 0xFF) == 0xEF
                            && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) ? 3 : 0;
                    return new String(b, off, b.length - off, StandardCharsets.UTF_8);
                }
            } finally { conn.disconnect(); }
        }
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
}
