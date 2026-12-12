package com.kadri.m3uchecker;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.kadri.m3uchecker.core.LatinDigits;
import com.kadri.m3uchecker.core.XtreamCredentials;
import com.kadri.m3uchecker.core.XtreamSupport;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** شاشة فحص صلاحية سيرفر Xtream (دالة فحص قوية عبر player_api.php). */
public class XtreamActivity extends BaseActivity {

    private EditText etServer, etUser, etPass;
    private Button btnCheck;
    private View resultCard;
    private TextView tvStatus, tvExpiry, tvDays, tvConn, tvError, tvServer;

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
        tvServer = findViewById(R.id.tvServer); // قد لا يكون موجوداً في XML الحالي

        // ملء تلقائي من intent (لصق ذكي)
        if (getIntent() != null) {
            String s = getIntent().getStringExtra("server");
            String u = getIntent().getStringExtra("username");
            String p = getIntent().getStringExtra("password");
            if (s != null && u != null) { etServer.setText(s); etUser.setText(u); etPass.setText(p == null ? "" : p); }
        }

        btnCheck.setOnClickListener(v -> check());
    }

    private void check() {
        final String server = etServer.getText().toString().trim();
        final String user = etUser.getText().toString().trim();
        final String pass = etPass.getText().toString();

        if (server.isEmpty() || user.isEmpty()) { tvError.setText(getString(R.string.msg_empty_url)); resultCard.setVisibility(View.GONE); return; }

        tvError.setText("");
        resultCard.setVisibility(View.GONE);
        btnCheck.setEnabled(false);

        final int timeout = Prefs.timeoutMs(this);
        new Thread(() -> {
            XtreamInfo info;
            try { info = XtreamClient.query(server, user, pass, timeout); }
            catch (Throwable t) { info = new XtreamInfo(); info.error = String.valueOf(t); }
            final XtreamInfo f = info;
            main.post(() -> render(f));
        }).start();
    }

    private void render(XtreamInfo info) {
        btnCheck.setEnabled(true);

        if (!info.reached) {
            tvError.setText(getString(R.string.xtream_failed) + (info.error.isEmpty() ? "" : "\n" + info.error));
            return;
        }

        boolean active = info.active();
        String statusRaw = info.status;
        String statusText = active ? getString(R.string.xtream_active) : getString(R.string.xtream_expired);
        if (!statusRaw.isEmpty() && !"Active".equalsIgnoreCase(statusRaw)) statusText = statusRaw; // Expired/Banned...
        else if (!statusRaw.isEmpty()) statusText = getString(R.string.xtream_active);
        tvStatus.setText(getString(R.string.xtream_status) + ": " + statusText);

        // تاريخ الانتهاء + المدة المتبقية
        if (info.expiryUnknown) {
            tvExpiry.setText(getString(R.string.xtream_expiry) + ": " + getString(R.string.xtream_unknown));
            tvDays.setText("");
        } else if (info.noExpiry || info.expMillis < 0) {
            tvExpiry.setText(getString(R.string.xtream_expiry) + ": " + getString(R.string.xtream_no_expiry));
            tvDays.setText("");
        } else {
            DateFormat fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault());
            tvExpiry.setText(getString(R.string.xtream_expiry) + ": " + LatinDigits.normalize(fmt.format(new Date(info.expMillis))));
            long now = System.currentTimeMillis();
            if (info.expMillis <= now) {
                tvDays.setText(getString(R.string.xtream_expired));
            } else {
                long ms = info.expMillis - now;
                long days = ms / 86_400_000L;
                long hours = (ms % 86_400_000L) / 3_600_000L;
                String rem = days > 0
                        ? getString(R.string.xtream_days_left, days) + (hours > 0 ? " + " + hours + " h" : "")
                        : (hours > 0 ? hours + " h" : getString(R.string.xtream_days_left, 0));
                tvDays.setText(rem);
            }
        }

        // اتصالات
        StringBuilder conn = new StringBuilder();
        conn.append(getString(R.string.xtream_max_conn, info.maxConnections.isEmpty() ? "?" : LatinDigits.normalize(info.maxConnections)));
        conn.append("   ").append(getString(R.string.xtream_active_conn, info.activeConnections.isEmpty() ? "?" : LatinDigits.normalize(info.activeConnections)));
        tvConn.setText(conn.toString());

        // server_info
        if (tvServer != null) {
            StringBuilder srv = new StringBuilder();
            if (!info.serverProtocol.isEmpty()) srv.append(info.serverProtocol).append("://");
            if (!info.serverUrl.isEmpty()) srv.append(info.serverUrl);
            if (!info.serverPort.isEmpty()) srv.append(":").append(LatinDigits.normalize(info.serverPort));
            if (!info.timezone.isEmpty()) srv.append(" • ").append(info.timezone);
            tvServer.setText(srv.toString());
        }

        // سبب الفشل إن وُجد (حساب غير نشط لكن الرد وصل)
        if (!info.error.isEmpty() && !active) {
            tvError.setText(info.error);
        }

        resultCard.setVisibility(View.VISIBLE);
    }
}
