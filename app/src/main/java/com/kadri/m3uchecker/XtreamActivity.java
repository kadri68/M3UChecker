package com.kadri.m3uchecker;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.kadri.m3uchecker.core.XtreamCredentials;
import com.kadri.m3uchecker.core.XtreamSupport;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;

/** شاشة فحص صلاحية سيرفر Xtream: الحالة + تاريخ الانتهاء + الأيام المتبقية. */
public class XtreamActivity extends BaseActivity {

    private EditText etServer, etUser, etPass;
    private Button btnCheck;
    private View resultCard;
    private TextView tvStatus, tvExpiry, tvDays, tvConn, tvError;

    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_xtream);

        etServer = findViewById(R.id.etServer);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        btnCheck = findViewById(R.id.btnCheck);
        resultCard = findViewById(R.id.resultCard);
        tvStatus = findViewById(R.id.tvStatus);
        tvExpiry = findViewById(R.id.tvExpiry);
        tvDays = findViewById(R.id.tvDays);
        tvConn = findViewById(R.id.tvConn);
        tvError = findViewById(R.id.tvError);

        // ملء تلقائي من intent إن وُجدت بيانات مرصودة
        XtreamCredentials detected = null;
        if (getIntent() != null) {
            String s = getIntent().getStringExtra("server");
            String u = getIntent().getStringExtra("username");
            String p = getIntent().getStringExtra("password");
            if (s != null && u != null) detected = new XtreamCredentials(s, u, p == null ? "" : p);
        }
        if (detected != null) {
            etServer.setText(detected.server);
            etUser.setText(detected.username);
            etPass.setText(detected.password);
        }

        btnCheck.setOnClickListener(v -> check());
    }

    private void check() {
        final String server = etServer.getText().toString().trim();
        final String user = etUser.getText().toString().trim();
        final String pass = etPass.getText().toString();

        if (server.isEmpty() || user.isEmpty()) {
            tvError.setText(getString(R.string.msg_empty_url));
            resultCard.setVisibility(View.GONE);
            return;
        }

        tvError.setText("");
        resultCard.setVisibility(View.GONE);
        btnCheck.setEnabled(false);

        final String apiUrl = XtreamSupport.buildPlayerApiUrl(server, user, pass);

        new Thread(() -> {
            String body = null;
            String error = null;
            try {
                body = httpGet(apiUrl, Prefs.timeoutMs(this));
            } catch (Exception e) {
                error = e.getClass().getSimpleName() + ": " + (e.getMessage() == null ? "" : e.getMessage());
            }
            final String fBody = body;
            final String fError = error;
            main.post(() -> render(fBody, fError));
        }).start();
    }

    private void render(String body, String error) {
        btnCheck.setEnabled(true);
        if (error != null) {
            tvError.setText(getString(R.string.xtream_failed) + "\n" + error);
            return;
        }
        if (body == null || body.trim().isEmpty()) {
            tvError.setText(getString(R.string.xtream_failed));
            return;
        }

        try {
            JSONObject root = new JSONObject(body);
            JSONObject userInfo = root.optJSONObject("user_info");
            if (userInfo == null) {
                tvError.setText(getString(R.string.xtream_failed));
                return;
            }

            // auth: 1 ناجح، 0 فشل
            int auth = userInfo.optInt("auth", 0);
            String statusRaw = userInfo.optString("status", "");
            boolean active = auth == 1 && !"Expired".equalsIgnoreCase(statusRaw) && !"Banned".equalsIgnoreCase(statusRaw);

            // exp_date: ثواني Unix كسلسلة، أو null/فارغ = بلا انتهاء
            long expMillis = -1;
            String expRaw = userInfo.optString("exp_date", "");
            if (expRaw != null && !expRaw.isEmpty() && !"null".equalsIgnoreCase(expRaw)) {
                try {
                    expMillis = Long.parseLong(expRaw.trim()) * 1000L;
                } catch (NumberFormatException ignored) { }
            }
            // لا تعتبر التاريخ الفارغ انتهاءً
            boolean noExpiry = expMillis < 0;

            String statusText;
            if (!active) {
                statusText = getString(R.string.xtream_expired);
            } else {
                statusText = getString(R.string.xtream_active);
            }
            if (!statusRaw.isEmpty()) statusText += " (" + statusRaw + ")";
            tvStatus.setText(getString(R.string.xtream_status) + ": " + statusText);

            if (noExpiry) {
                tvExpiry.setText(getString(R.string.xtream_expiry) + ": " + getString(R.string.xtream_no_expiry));
                tvDays.setText("");
            } else {
                DateFormat fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
                tvExpiry.setText(getString(R.string.xtream_expiry) + ": " + fmt.format(new Date(expMillis)));
                long now = System.currentTimeMillis();
                if (expMillis <= now) {
                    tvDays.setText(getString(R.string.xtream_expired));
                } else {
                    long days = XtreamSupport.daysRemaining(expMillis, now);
                    tvDays.setText(getString(R.string.xtream_days_left, days));
                }
            }

            String maxConn = userInfo.optString("max_connections", "");
            String activeConn = userInfo.optString("active_cons", "");
            StringBuilder conn = new StringBuilder();
            if (!maxConn.isEmpty()) conn.append(getString(R.string.xtream_max_conn, maxConn));
            if (!activeConn.isEmpty()) {
                if (conn.length() > 0) conn.append("   ");
                conn.append(getString(R.string.xtream_active_conn, activeConn));
            }
            tvConn.setText(conn.toString());

            resultCard.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            tvError.setText(getString(R.string.xtream_failed) + "\n" + e.getMessage());
        }
    }

    private static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "M3UChecker/1.0");
        conn.setInstanceFollowRedirects(true);
        try {
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }
}
