package com.kadri.m3uchecker;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

/** تطبيق اللغة (العربية/الإنجليزية) وتحجيم الخط. */
public final class LocaleHelper {

    private LocaleHelper() { }

    public static Context wrap(Context base) {
        String lang = Prefs.language(base);
        Locale locale;
        if (Prefs.LANG_AR.equals(lang)) {
            locale = new Locale("ar");
        } else if (Prefs.LANG_EN.equals(lang)) {
            locale = new Locale("en");
        } else {
            locale = null; // لغة النظام
        }

        Configuration config = new Configuration(base.getResources().getConfiguration());

        // تحجيم الخط المخصّص
        float systemScale = base.getResources().getConfiguration().fontScale;
        // إعادة الضبط من النظام ثم ضرب معامل التطبيق لتفادي التراكم
        float appScale = Prefs.fontScale(base);
        config.fontScale = systemScale * appScale;

        if (locale != null) {
            Locale.setDefault(locale);
            config.setLocale(locale);
            config.setLayoutDirection(locale);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            return base.createConfigurationContext(config);
        } else {
            //noinspection deprecation
            base.getResources().updateConfiguration(config, base.getResources().getDisplayMetrics());
            return base;
        }
    }
}
