package com.kadri.m3uchecker;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

/** شاشة إعدادات التخصيص: اللغة، السمة، حجم الخط، المهلة، التوازي. */
public class SettingsActivity extends BaseActivity {

    private Spinner spLanguage, spTheme, spFont;
    private EditText etTimeout, etParallelism;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        spLanguage = findViewById(R.id.spLanguage);
        spTheme = findViewById(R.id.spTheme);
        spFont = findViewById(R.id.spFont);
        etTimeout = findViewById(R.id.etTimeout);
        etParallelism = findViewById(R.id.etParallelism);
        Button btnSave = findViewById(R.id.btnSave);

        String[] langs = {getString(R.string.lang_system), getString(R.string.lang_ar), getString(R.string.lang_en)};
        String[] themes = {getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)};
        String[] fonts = {getString(R.string.font_small), getString(R.string.font_medium),
                getString(R.string.font_large), getString(R.string.font_xlarge)};

        spLanguage.setAdapter(simpleAdapter(langs));
        spTheme.setAdapter(simpleAdapter(themes));
        spFont.setAdapter(simpleAdapter(fonts));

        // اختيارات حالية
        spLanguage.setSelection(langIndex(Prefs.language(this)));
        spTheme.setSelection(themeIndex(Prefs.theme(this)));
        spFont.setSelection(fontIndex(Prefs.font(this)));
        etTimeout.setText(String.valueOf(Prefs.timeoutMs(this)));
        etParallelism.setText(String.valueOf(Prefs.parallelism(this)));

        btnSave.setOnClickListener(v -> save());
    }

    private ArrayAdapter<String> simpleAdapter(String[] items) {
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    private void save() {
        SharedPreferences.Editor e = Prefs.sp(this).edit();

        // اللغة
        String langVal = Prefs.LANG_SYSTEM;
        int lp = spLanguage.getSelectedItemPosition();
        if (lp == 1) langVal = Prefs.LANG_AR; else if (lp == 2) langVal = Prefs.LANG_EN;
        e.putString(Prefs.KEY_LANGUAGE, langVal);

        // السمة
        String themeVal = Prefs.THEME_SYSTEM;
        int tp = spTheme.getSelectedItemPosition();
        if (tp == 1) themeVal = Prefs.THEME_LIGHT; else if (tp == 2) themeVal = Prefs.THEME_DARK;
        e.putString(Prefs.KEY_THEME, themeVal);

        // حجم الخط
        String[] fontVals = {"small", "medium", "large", "xlarge"};
        int fp = spFont.getSelectedItemPosition();
        e.putString(Prefs.KEY_FONT, fontVals[Math.max(0, Math.min(fp, fontVals.length - 1))]);

        // المهلة
        int timeout = parseInt(etTimeout.getText().toString(), Prefs.DEFAULT_TIMEOUT, 500, 120000);
        e.putInt(Prefs.KEY_TIMEOUT, timeout);

        // التوازي
        int parallel = parseInt(etParallelism.getText().toString(), Prefs.DEFAULT_PARALLELISM, 1, 64);
        e.putInt(Prefs.KEY_PARALLELISM, parallel);

        e.apply();

        Toast.makeText(this, getString(R.string.msg_settings_saved), Toast.LENGTH_SHORT).show();
        // إعادة إنشاء الشاشات لتطبيق اللغة/السمة/الخط
        setResult(RESULT_OK);
        recreate();
    }

    private int parseInt(String s, int def, int min, int max) {
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }

    private int langIndex(String v) {
        if (Prefs.LANG_AR.equals(v)) return 1;
        if (Prefs.LANG_EN.equals(v)) return 2;
        return 0;
    }

    private int themeIndex(String v) {
        if (Prefs.THEME_LIGHT.equals(v)) return 1;
        if (Prefs.THEME_DARK.equals(v)) return 2;
        return 0;
    }

    private int fontIndex(String v) {
        if ("small".equals(v)) return 0;
        if ("large".equals(v)) return 2;
        if ("xlarge".equals(v)) return 3;
        return 1;
    }
}
