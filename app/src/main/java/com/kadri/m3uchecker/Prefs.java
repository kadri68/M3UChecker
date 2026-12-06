package com.kadri.m3uchecker;

import android.content.Context;
import android.content.SharedPreferences;

/** إعدادات التخصيص المحفوظة. */
public final class Prefs {
    private static final String NAME = "m3uchecker_prefs";

    public static final String KEY_LANGUAGE = "language";   // system | ar | en
    public static final String KEY_THEME = "theme";          // system | light | dark
    public static final String KEY_FONT = "font";
    public static final String KEY_FONT_FAMILY = "font_family";            // small | medium | large | xlarge
    public static final String KEY_TIMEOUT = "timeout_ms";   // int
    public static final String KEY_PARALLELISM = "parallelism"; // int

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_AR = "ar";
    public static final String LANG_EN = "en";

    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    public static final int DEFAULT_TIMEOUT = 8000;
    public static final int DEFAULT_PARALLELISM = 8;

    private Prefs() { }

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String language(Context c) { return sp(c).getString(KEY_LANGUAGE, LANG_SYSTEM); }
    public static String theme(Context c) { return sp(c).getString(KEY_THEME, THEME_SYSTEM); }
    public static String fontFamily(Context c) { return sp(c).getString(KEY_FONT_FAMILY, "sans-serif"); }
    public static String font(Context c) { return sp(c).getString(KEY_FONT, "medium"); }
    public static int timeoutMs(Context c) { return sp(c).getInt(KEY_TIMEOUT, DEFAULT_TIMEOUT); }
    public static int parallelism(Context c) { return sp(c).getInt(KEY_PARALLELISM, DEFAULT_PARALLELISM); }

    /** معامل تحجيم الخط المخصّص (يُضرب في fontScale للنظام). */
    public static float fontScale(Context c) {
        String f = font(c);
        switch (f) {
            case "small": return 0.85f;
            case "large": return 1.20f;
            case "xlarge": return 1.40f;
            case "medium":
            default: return 1.0f;
        }
    }

    /** السمة الداكنة فعلياً (بعد احتساب system). */
    public static boolean isDark(Context c) {
        String t = theme(c);
        if (THEME_DARK.equals(t)) return true;
        if (THEME_LIGHT.equals(t)) return false;
        int mode = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
