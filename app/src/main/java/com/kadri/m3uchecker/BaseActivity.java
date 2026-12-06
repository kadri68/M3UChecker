package com.kadri.m3uchecker;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.graphics.Typeface;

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

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        applyFontFamily(getWindow().getDecorView(), Prefs.fontFamily(this));
    }

    /** تطبيق نوع الخط على كل النصوص. */
    public static void applyFontFamily(View root, String family) {
        if (root == null) return;
        if (root instanceof TextView) {
            TextView tv = (TextView) root;
            boolean bold = tv.getTypeface() != null && tv.getTypeface().isBold();
            int italic = tv.getTypeface() != null && tv.getTypeface().isItalic() ? Typeface.ITALIC : Typeface.NORMAL;
            int style = (bold ? Typeface.BOLD : Typeface.NORMAL) | italic;
            try { tv.setTypeface(Typeface.create(family, style)); } catch (Exception ignored) { }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) applyFontFamily(g.getChildAt(i), family);
        }
    }
}
