package com.kadri.m3uchecker.core;

/** الأرقام اللاتينية (0-9) دائماً، مهما كانت لغة الواجهة. */
public final class LatinDigits {

    private LatinDigits() { }

    /** يحوّل الأرقام العربية المشرقية (٠-٩) والفارسية (۰-۹) إلى لاتينية. */
    public static String normalize(String s) {
        if (s == null) return "";
        StringBuilder out = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char replacement = c;
            if (c >= '\u0660' && c <= '\u0669') replacement = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') replacement = (char) ('0' + (c - '\u06F0'));
            if (replacement != c && out == null) {
                out = new StringBuilder(s.length());
                out.append(s, 0, i);
            }
            if (out != null) out.append(replacement);
        }
        return out == null ? s : out.toString();
    }
}
