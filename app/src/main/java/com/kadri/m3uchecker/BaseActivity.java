package com.kadri.m3uchecker;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;

/** أساس يطبّق السمة (فاتح/داكن) واللغة وحجم الخط قبل تحميل الشاشة. */
public abstract class BaseActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyTheme();
        super.onCreate(savedInstanceState);
    }

    protected void applyTheme() {
        setTheme(Prefs.isDark(this) ? R.style.AppThemeDark : R.style.AppTheme);
    }
}
