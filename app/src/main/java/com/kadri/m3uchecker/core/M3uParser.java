package com.kadri.m3uchecker.core;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * محلّل قوائم M3U (M3U/M3U8 للقوائم النصية، وليس بث HLS المتولّد).
 * يدعم: BOM، نهايات أسطر CRLF/LF/CR، #EXTM3U، #EXTINF مع خصائص key="value"،
 * الفاصلة داخل الاقتباسات، #EXTGRP، والتعليقات، والمسارات النسبية عبر baseUri.
 */
public final class M3uParser {

    private static final Pattern ATTRIBUTE_PATTERN = Pattern.compile(
            "([A-Za-z0-9_-]+)=(?:\"([^\"]*)\"|'([^']*)'|([^\\s,\"]+))");

    private M3uParser() { }

    public static List<M3uEntry> parse(String content) {
        return parse(content, null);
    }

    /**
     * @param content نص قائمة M3U الكامل.
     * @param baseUri المسار الأصلي للقائمة (ملف أو رابط) لاستخدامه في حل المسارات النسبية، أو null.
     */
    public static List<M3uEntry> parse(String content, String baseUri) {
        List<M3uEntry> entries = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return entries;
        }

        // إزالة علامة BOM إن وُجدت
        if (content.charAt(0) == '\uFEFF') {
            content = content.substring(1);
        }
        // (المحرف أعلاه هو U+FEFF بصمة الترميز)

        String[] lines = content.split("\\r\\n|\\n|\\r", -1);

        String pendingExtInf = null;
        String pendingTitle = "";
        double pendingDuration = -1;
        List<String> pendingAttributes = new ArrayList<>(); // خصائص خام من #EXTINF قبل الفاصلة
        java.util.Map<String, String> pendingAttrMap = new java.util.LinkedHashMap<>();
        List<String> pendingExtraTags = new ArrayList<>();

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            // تجاهل الفاصلة المنقوطة البادئة في بعض الملفات
            if (line.startsWith(";")) {
                continue;
            }

            if (line.startsWith("#")) {
                if (line.regionMatches(true, 0, "#EXTINF:", 0, 8)) {
                    if (pendingExtInf != null) {
                        // Previous entry never got a URL; its tags must not
                        // leak into this entry.
                        pendingExtraTags.clear();
                    }
                    pendingExtInf = line;
                    parseExtInf(line, pendingAttrMap);
                    pendingAttributes.clear();
                    pendingTitle = extractTitle(line);
                    pendingDuration = extractDuration(line);
                } else if (line.regionMatches(true, 0, "#EXTM3U", 0, 7)) {
                    // سطر رأس القائمة، يحتوي خصائص عامة اختيارية؛ لا يُضاف كعنصر
                } else {
                    // وسم إضافي (#EXTGRP، #EXTVLCOPT، #KODIPROP، #EXT-X-... إلخ) يُرفق بالعنصر التالي
                    pendingExtraTags.add(line);
                }
                continue;
            }

            // سطر غير معلّق = رابط
            M3uEntry entry = new M3uEntry();
            entry.setOriginalUrl(line);
            entry.setUrl(resolveUrl(line, baseUri));
            entry.setRawExtInf(pendingExtInf);
            entry.setTitle(pendingTitle);
            entry.setDurationSeconds(pendingDuration);
            entry.getAttributes().putAll(pendingAttrMap);
            entry.getExtraTags().addAll(pendingExtraTags);

            // #EXTGRP يعمل كبديل لخاصية group-title إن لم تكن موجودة
            if (!entry.getAttributes().containsKey("group-title")) {
                String extGrp = findExtGrp(pendingExtraTags);
                if (extGrp != null) {
                    entry.getAttributes().put("group-title", extGrp);
                }
            }

            entries.add(entry);

            // إعادة تعيين الحالة المؤقتة
            pendingExtInf = null;
            pendingTitle = "";
            pendingDuration = -1;
            pendingAttrMap.clear();
            pendingAttributes.clear();
            pendingExtraTags.clear();
        }

        return entries;
    }

    /** يحلّل سطر #EXTINF ويملأ خريطة الخصائص. */
    private static void parseExtInf(String line, java.util.Map<String, String> outAttr) {
        outAttr.clear();
        String body = line.substring("#EXTINF:".length());
        int commaIdx = findUnquotedComma(body);
        String attrPart = commaIdx >= 0 ? body.substring(0, commaIdx) : body;

        // أزل المدة الرقمية الأولى
        String trimmed = attrPart.trim();
        int sp = indexOfWhitespace(trimmed);
        String afterDuration = sp >= 0 ? trimmed.substring(sp + 1).trim() : "";

        Matcher m = ATTRIBUTE_PATTERN.matcher(afterDuration);
        while (m.find()) {
            String key = m.group(1).toLowerCase(java.util.Locale.ROOT);
            String value = m.group(2) != null ? m.group(2)
                    : m.group(3) != null ? m.group(3)
                    : m.group(4) != null ? m.group(4) : "";
            outAttr.put(key, value);
        }
    }

    /** عنوان العنصر = ما بعد أول فاصلة غير مقتبسة في سطر #EXTINF. */
    private static String extractTitle(String line) {
        String body = line.substring("#EXTINF:".length());
        int commaIdx = findUnquotedComma(body);
        if (commaIdx < 0) {
            return "";
        }
        return body.substring(commaIdx + 1).trim();
    }

    /** المدة بالثواني، -1 للبث المباشر أو القيمة غير الصالحة. */
    private static double extractDuration(String line) {
        String body = line.substring("#EXTINF:".length());
        int commaIdx = findUnquotedComma(body);
        String attrPart = (commaIdx >= 0 ? body.substring(0, commaIdx) : body).trim();
        int sp = indexOfWhitespace(attrPart);
        String durationToken = sp >= 0 ? attrPart.substring(0, sp) : attrPart;
        try {
            return Double.parseDouble(durationToken.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** أول فاصلة ليست داخل علامات اقتباس. */
    private static int findUnquotedComma(String s) {
        boolean inDouble = false;
        boolean inSingle = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            } else if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == ',' && !inDouble && !inSingle) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOfWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static String findExtGrp(List<String> tags) {
        for (String tag : tags) {
            if (tag.regionMatches(true, 0, "#EXTGRP:", 0, 8)) {
                return tag.substring(8).trim();
            }
        }
        return null;
    }

    /** يحلّ المسارات النسبية بالنسبة لموقع القائمة إن أمكن. */
    private static String resolveUrl(String url, String baseUri) {
        if (baseUri == null || baseUri.isEmpty()) {
            return url;
        }
        try {
            URI base = new URI(baseUri);
            // إن كان الرابط يحتوي بروتوكولاً خاصاً به فهو مطلق بالفعل
            if (new URI(url).isAbsolute()) {
                return url;
            }
            return base.resolve(url).toString();
        } catch (Exception e) {
            return url;
        }
    }
}
