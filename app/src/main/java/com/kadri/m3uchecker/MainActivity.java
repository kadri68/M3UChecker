package com.kadri.m3uchecker;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.kadri.m3uchecker.core.CheckResult;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.M3uParser;
import com.kadri.m3uchecker.core.PlaylistExporter;
import com.kadri.m3uchecker.core.StreamChecker;
import com.kadri.m3uchecker.core.StreamStatus;
import com.kadri.m3uchecker.core.XtreamCredentials;
import com.kadri.m3uchecker.core.XtreamSupport;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** الشاشة الرئيسية. */
public class MainActivity extends BaseActivity {

    private static final int REQ_PICK_M3U = 1;
    private static final int REQ_EXPORT_M3U = 2;
    private static final int REQ_SETTINGS = 3;

    private EditText editInput;
    private EditText editSourceUrl;
    private TextView tvSummary;
    private ProgressBar progress;
    private LinearLayout listStreams;

    private final List<Row> rows = new ArrayList<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService pool;
    private final AtomicInteger completed = new AtomicInteger(0);
    private volatile boolean scanning = false;

    private final StreamChecker checker = new StreamChecker();

    private XtreamCredentials lastXtream; // مرصود من آخر مصدر

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        editInput = findViewById(R.id.editInput);
        editSourceUrl = findViewById(R.id.editSourceUrl);
        tvSummary = findViewById(R.id.tvSummary);
        progress = findViewById(R.id.progress);
        listStreams = findViewById(R.id.listStreams);

        findViewById(R.id.btnPickFile).setOnClickListener(v -> pickM3uFile());
        findViewById(R.id.btnPaste).setOnClickListener(v -> pasteFromClipboard());
        findViewById(R.id.btnScanText).setOnClickListener(v -> scanText(editInput.getText().toString(), null));
        findViewById(R.id.btnLoadUrl).setOnClickListener(v -> loadUrlAndScan());
        findViewById(R.id.btnExport).setOnClickListener(v -> exportWorking());
        findViewById(R.id.btnMenu).setOnClickListener(this::showMenu);
        findViewById(R.id.btnClear).setOnClickListener(v -> clearAll());
        findViewById(R.id.btnExit).setOnClickListener(v -> exitApp());
        findViewById(R.id.btnLang).setOnClickListener(v -> toggleLanguage());
        findViewById(R.id.btnSmartPaste).setOnClickListener(v -> startActivity(new android.content.Intent(this, SmartPasteActivity.class)));
        findViewById(R.id.btnCopyWorking).setOnClickListener(v -> copyWorking());

        Intent incoming = getIntent();
        if (incoming != null && Intent.ACTION_VIEW.equals(incoming.getAction()) && incoming.getData() != null) {
            readFileIntoEditor(incoming.getData());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // تطبيق التغييرات من الإعدادات عند العودة
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        shutdownPool();
    }

    // ---------- المصدر ----------

    private void pickM3uFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try { startActivityForResult(intent, REQ_PICK_M3U); }
        catch (Exception e) { toast(getString(R.string.msg_read_error)); }
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip()) {
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).coerceToText(this);
                if (!TextUtils.isEmpty(text)) { editInput.setText(text); return; }
            }
        }
        toast(getString(R.string.msg_clipboard_empty));
    }

    /** تحميل قائمة M3U من رابط http/https (يشمل Xtream get.php) ثم الفحص. */
    private void loadUrlAndScan() {
        final String url = editSourceUrl.getText().toString().trim();
        if (url.isEmpty()) { toast(getString(R.string.msg_empty_url)); return; }

        // رصد Xtream من الرابط
        XtreamCredentials xc = XtreamSupport.detectFromUrl(url);
        if (xc != null) {
            lastXtream = xc;
            toast(getString(R.string.xtream_auto_detected));
        }

        new Thread(() -> {
            try {
                String text = httpGet(url, Prefs.timeoutMs(this));
                String base = url;
                mainHandler.post(() -> {
                    editInput.setText(text);
                    scanText(text, base);
                });
            } catch (Exception e) {
                mainHandler.post(() -> toast(getString(R.string.msg_load_error) + "\n" + e.getMessage()));
            }
        }).start();
    }

    /** زر المسح: يفرّغ المدخلات والنتائج. */
    private void clearAll() {
        editInput.setText("");
        editSourceUrl.setText("");
        shutdownPool();
        scanning = false;
        rows.clear();
        completed.set(0);
        progress.setProgress(0);
        progress.setMax(100);
        renderResults();
        updateSummary();
    }

    /** زر الخروج: إغلاق التطبيق. */
    private void exitApp() {
        shutdownPool();
        finishAffinity();
    }

    /** القائمة المنسدلة العلوية. */
    private void showMenu(View anchor) {
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor);
        popup.inflate(R.menu.main_menu);
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_lang) { toggleLanguage(); return true; }
            if (id == R.id.menu_smart) { startActivity(new android.content.Intent(this, SmartPasteActivity.class)); return true; }
            if (id == R.id.menu_xtream) { openXtream(); return true; }
            if (id == R.id.menu_settings) { startActivityForResult(new Intent(this, SettingsActivity.class), REQ_SETTINGS); return true; }
            if (id == R.id.menu_developer) { showDeveloper(); return true; }
            return false;
        });
        popup.show();
    }

    /** زر تبديل اللغة فوراً بين العربية والإنجليزية. */
    private void toggleLanguage() {
        String cur = Prefs.language(this);
        boolean arabicNow;
        if (Prefs.LANG_AR.equals(cur)) arabicNow = true;
        else if (Prefs.LANG_EN.equals(cur)) arabicNow = false;
        else arabicNow = new java.util.Locale(java.util.Locale.getDefault().getLanguage()).getLanguage().startsWith("ar");
        Prefs.sp(this).edit().putString(Prefs.KEY_LANGUAGE, arabicNow ? Prefs.LANG_EN : Prefs.LANG_AR).apply();
        recreate();
    }

    /** نسخ الروابط العاملة فقط إلى الحافظة. */
    private void copyWorking() {
        List<M3uEntry> working = collectWorking();
        if (working.isEmpty()) { toast(getString(R.string.msg_no_working)); return; }
        String content = PlaylistExporter.buildM3u(working);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) { cm.setPrimaryClip(ClipData.newPlainText("m3u", content)); toast(getString(R.string.msg_exported)); }
    }

    /** زر المطور. */
    private void showDeveloper() {
        String ltrL = "\u202A", ltrR = "\u202C"; // تضمين LTR للأرقام/الحروف اللاتينية داخل النص العربي
        String info = getString(R.string.developer_name_label) + " " + getString(R.string.developer_name)
                + " (" + getString(R.string.developer_position) + ")"
                + "\n" + getString(R.string.developer_email_label) + " " + ltrL + getString(R.string.developer_email) + ltrR
                + "\n" + getString(R.string.developer_phone_label) + " " + ltrL + getString(R.string.developer_phone) + ltrR;
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.developer_title))
                .setMessage(info)
                .setPositiveButton(getString(R.string.btn_send_email), (d, w) -> {
                    try {
                        Intent mail = new Intent(Intent.ACTION_SENDTO,
                                Uri.parse("mailto:" + getString(R.string.developer_email)));
                        mail.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name));
                        startActivity(mail);
                    } catch (Exception e) {
                        toast(getString(R.string.msg_load_error));
                    }
                })
                .setNegativeButton(getString(R.string.btn_close), null)
                .show();
    }

    private void openXtream() {
        Intent i = new Intent(this, XtreamActivity.class);
        if (lastXtream != null) {
            i.putExtra("server", lastXtream.server);
            i.putExtra("username", lastXtream.username);
            i.putExtra("password", lastXtream.password);
        }
        startActivity(i);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_M3U && resultCode == RESULT_OK && data != null && data.getData() != null) {
            String text = readUriAsText(data.getData());
            if (text != null) { editInput.setText(text); scanText(text, null); }
            else toast(getString(R.string.msg_read_error));
        } else if (requestCode == REQ_EXPORT_M3U && resultCode == RESULT_OK && data != null && data.getData() != null) {
            writeExport(data.getData());
        } else if (requestCode == REQ_SETTINGS) {
            recreate(); // تطبيق اللغة/السمة/حجم الخط الجديدة
        }
    }

    private void readFileIntoEditor(Uri uri) {
        String text = readUriAsText(uri);
        if (text != null) editInput.setText(text);
    }

    private String readUriAsText(Uri uri) {
        ContentResolver resolver = getContentResolver();
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) != -1) buffer.write(chunk, 0, n);
            byte[] bytes = buffer.toByteArray();
            int offset = 0;
            if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) offset = 3;
            return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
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
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            byte[] bytes = out.toByteArray();
            int offset = (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) ? 3 : 0;
            return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
        } finally { conn.disconnect(); }
    }

    // ---------- الفحص ----------

    private void scanText(String text, String baseUri) {
        if (scanning) { toast(getString(R.string.msg_running)); return; }

        List<M3uEntry> entries = M3uParser.parse(text, baseUri);
        rows.clear();
        completed.set(0);

        if (entries.isEmpty()) {
            renderResults();
            updateSummary();
            toast(getString(R.string.msg_no_entries));
            return;
        }

        for (M3uEntry e : entries) rows.add(new Row(e));
        renderResults();

        scanning = true;
        progress.setMax(entries.size());
        progress.setProgress(0);
        updateSummary();

        shutdownPool();
        int parallel = Math.max(1, Math.min(Prefs.parallelism(this), entries.size()));
        final int timeout = Prefs.timeoutMs(this);
        pool = Executors.newFixedThreadPool(parallel);

        for (Row row : rows) {
            pool.execute(() -> {
                CheckResult result;
                try { result = checker.check(row.entry.getUrl(), timeout); }
                catch (Throwable t) { result = new CheckResult(StreamStatus.BROKEN, -1, row.entry.getUrl(), 0, String.valueOf(t)); }
                row.result = result;
                int done = completed.incrementAndGet();
                mainHandler.post(() -> { renderResults(); progress.setProgress(done); updateSummary(); });
            });
        }

        ExecutorService current = pool;
        new Thread(() -> {
            current.shutdown();
            try { current.awaitTermination(10, TimeUnit.MINUTES); } catch (InterruptedException ignored) { }
            scanning = false;
            mainHandler.post(() -> { renderResults(); updateSummary(); });
        }).start();
    }

    private void shutdownPool() { if (pool != null) { pool.shutdownNow(); pool = null; } }

    private void updateSummary() {
        int working = 0, broken = 0, unsupported = 0, total = rows.size();
        for (Row r : rows) {
            if (r.result == null) continue;
            switch (r.result.getStatus()) {
                case WORKING: working++; break;
                case BROKEN: broken++; break;
                case UNSUPPORTED: unsupported++; break;
            }
        }
        if (scanning) tvSummary.setText(getString(R.string.summary_live, total, completed.get(), working, broken + unsupported));
        else if (total == 0) tvSummary.setText(getString(R.string.summary_idle));
        else tvSummary.setText(getString(R.string.summary_done, working, broken, unsupported, total));
    }

    // ---------- التصدير ----------

    private void exportWorking() {
        List<M3uEntry> working = collectWorking();
        if (working.isEmpty()) { toast(getString(R.string.msg_no_working)); return; }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/x-mpegurl");
        intent.putExtra(Intent.EXTRA_TITLE, "m3uchecker_working.m3u");
        try { startActivityForResult(intent, REQ_EXPORT_M3U); }
        catch (Exception e) { toast(getString(R.string.msg_export_error)); }
    }

    private List<M3uEntry> collectWorking() {
        List<M3uEntry> working = new ArrayList<>();
        synchronized (rows) {
            for (Row r : rows) if (r.result != null && r.result.getStatus() == StreamStatus.WORKING) working.add(r.entry);
        }
        return working;
    }

    private void writeExport(Uri uri) {
        String content = PlaylistExporter.buildM3u(collectWorking());
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new java.io.IOException("null stream");
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
            toast(getString(R.string.msg_exported));
        } catch (Exception e) { toast(getString(R.string.msg_export_error)); }
    }

    /** إعادة رسم النتائج داخل حاوية قابلة للتمرير. */
    private void renderResults() {
        if (listStreams == null) return;
        listStreams.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (Row r : rows) {
            View v = inflater.inflate(R.layout.item_stream, listStreams, false);
            StreamAdapter.bind(this, v, r);
            listStreams.addView(v);
        }
    }

    private void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }

    static final class Row {
        final M3uEntry entry;
        volatile CheckResult result;
        Row(M3uEntry entry) { this.entry = entry; }
    }
}
