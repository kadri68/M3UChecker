package com.kadri.m3uchecker;

import android.app.Activity;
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
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.kadri.m3uchecker.core.CheckResult;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.M3uParser;
import com.kadri.m3uchecker.core.PlaylistExporter;
import com.kadri.m3uchecker.core.StreamChecker;
import com.kadri.m3uchecker.core.StreamStatus;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * الشاشة الرئيسية: تحميل قائمة M3U (ملف أو نص ملصق)، فحص كل رابط،
 * وعرض أيها يعمل وأيها لا يعمل، وتصدير العاملة فقط.
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_M3U = 1;
    private static final int REQ_EXPORT_M3U = 2;

    private EditText editInput;
    private TextView tvSummary;
    private ProgressBar progress;
    private ListView listStreams;
    private Button btnExport;

    private final List<Row> rows = new ArrayList<>();
    private StreamAdapter adapter;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService pool;
    private final AtomicInteger completed = new AtomicInteger(0);
    private volatile boolean scanning = false;

    private final StreamChecker checker = new StreamChecker();
    private static final int TIMEOUT_MS = StreamChecker.DEFAULT_TIMEOUT_MS;
    private static final int MAX_PARALLEL = 8;

    // ---------- دورة الحياة ----------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        editInput = findViewById(R.id.editInput);
        tvSummary = findViewById(R.id.tvSummary);
        progress = findViewById(R.id.progress);
        listStreams = findViewById(R.id.listStreams);
        btnExport = findViewById(R.id.btnExport);

        adapter = new StreamAdapter(this, rows);
        listStreams.setAdapter(adapter);

        findViewById(R.id.btnPickFile).setOnClickListener(v -> pickM3uFile());
        findViewById(R.id.btnPaste).setOnClickListener(v -> pasteFromClipboard());
        findViewById(R.id.btnScanText).setOnClickListener(v -> scanText(editInput.getText().toString(), null));
        btnExport.setOnClickListener(v -> exportWorking());

        // فتح ملف m3u عبر intent من مدير الملفات
        Intent incoming = getIntent();
        if (incoming != null && Intent.ACTION_VIEW.equals(incoming.getAction()) && incoming.getData() != null) {
            readFileIntoEditor(incoming.getData());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        shutdownPool();
    }

    // ---------- تحميل المدخل ----------

    private void pickM3uFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_PICK_M3U);
        } catch (Exception e) {
            toast(getString(R.string.msg_read_error));
        }
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip()) {
            ClipData clip = cm.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).coerceToText(this);
                if (!TextUtils.isEmpty(text)) {
                    editInput.setText(text);
                    return;
                }
            }
        }
        toast(getString(R.string.msg_clipboard_empty));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_M3U && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String text = readUriAsText(uri);
            if (text != null) {
                editInput.setText(text);
                scanText(text, null);
            } else {
                toast(getString(R.string.msg_read_error));
            }
        } else if (requestCode == REQ_EXPORT_M3U && resultCode == RESULT_OK && data != null && data.getData() != null) {
            writeExport(data.getData());
        }
    }

    private void readFileIntoEditor(Uri uri) {
        String text = readUriAsText(uri);
        if (text != null) {
            editInput.setText(text);
        }
    }

    private String readUriAsText(Uri uri) {
        ContentResolver resolver = getContentResolver();
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, n);
            }
            byte[] bytes = buffer.toByteArray();
            // إزالة BOM إن وُجد
            int offset = 0;
            if (bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
                offset = 3;
            }
            return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- الفحص ----------

    private void scanText(String text, String baseUri) {
        if (scanning) {
            toast(getString(R.string.msg_running));
            return;
        }

        List<M3uEntry> entries = M3uParser.parse(text, baseUri);
        rows.clear();
        completed.set(0);

        if (entries.isEmpty()) {
            adapter.notifyDataSetChanged();
            updateSummary();
            toast(getString(R.string.msg_no_entries));
            return;
        }

        for (M3uEntry e : entries) {
            rows.add(new Row(e));
        }
        adapter.notifyDataSetChanged();

        scanning = true;
        progress.setMax(entries.size());
        progress.setProgress(0);
        updateSummary();

        shutdownPool();
        pool = Executors.newFixedThreadPool(Math.min(MAX_PARALLEL, entries.size()));

        for (Row row : rows) {
            pool.execute(() -> {
                CheckResult result;
                try {
                    result = checker.check(row.entry.getUrl(), TIMEOUT_MS);
                } catch (Throwable t) {
                    result = new CheckResult(StreamStatus.BROKEN, -1,
                            row.entry.getUrl(), 0, String.valueOf(t));
                }
                row.result = result;
                int done = completed.incrementAndGet();
                mainHandler.post(() -> {
                    adapter.notifyDataSetChanged();
                    progress.setProgress(done);
                    updateSummary();
                });
            });
        }

        // إنهاء المؤشر عند اكتمال الكل
        ExecutorService current = pool;
        new Thread(() -> {
            current.shutdown();
            try {
                current.awaitTermination(10, TimeUnit.MINUTES);
            } catch (InterruptedException ignored) { }
            scanning = false;
            mainHandler.post(() -> {
                adapter.notifyDataSetChanged();
                updateSummary();
            });
        }).start();
    }

    private void shutdownPool() {
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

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
        if (scanning) {
            tvSummary.setText(getString(R.string.summary_running, completed.get(), total));
        } else if (total == 0) {
            tvSummary.setText(getString(R.string.summary_idle));
        } else {
            tvSummary.setText(getString(R.string.summary_done, working, broken, unsupported, total));
        }
    }

    // ---------- التصدير ----------

    private void exportWorking() {
        List<M3uEntry> working = new ArrayList<>();
        synchronized (rows) {
            for (Row r : rows) {
                if (r.result != null && r.result.getStatus() == StreamStatus.WORKING) {
                    working.add(r.entry);
                }
            }
        }
        if (working.isEmpty()) {
            toast(getString(R.string.msg_no_working));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/x-mpegurl");
        intent.putExtra(Intent.EXTRA_TITLE, "m3uchecker_working.m3u");
        try {
            startActivityForResult(intent, REQ_EXPORT_M3U);
        } catch (Exception e) {
            toast(getString(R.string.msg_export_error));
        }
    }

    private void writeExport(Uri uri) {
        List<M3uEntry> working = new ArrayList<>();
        synchronized (rows) {
            for (Row r : rows) {
                if (r.result != null && r.result.getStatus() == StreamStatus.WORKING) {
                    working.add(r.entry);
                }
            }
        }
        String content = PlaylistExporter.buildM3u(working);
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new java.io.IOException("null stream");
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
            toast(getString(R.string.msg_exported));
        } catch (Exception e) {
            toast(getString(R.string.msg_export_error));
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ---------- نموذج الصف ----------

    static final class Row {
        final M3uEntry entry;
        volatile CheckResult result; // null = قيد الفحص

        Row(M3uEntry entry) { this.entry = entry; }
    }
}
