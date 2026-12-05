package com.kadri.m3uchecker.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** عنصر واحد (قناة / رابط) داخل قائمة M3U. */
public final class M3uEntry {
    private String title = "";
    private String originalUrl = "";
    private String url = "";                 // الرابط بعد معالجة المسارات النسبية إن أمكن
    private double durationSeconds = -1;     // -1 للبث المباشر
    private String rawExtInf;                // سطر #EXTINF الأصلي كما ورد
    private final Map<String, String> attributes = new LinkedHashMap<>();
    private final List<String> extraTags = new ArrayList<>(); // وسوم إضافية مثل #EXTGRP و#EXTVLCOPT

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title == null ? "" : title; }

    public String getOriginalUrl() { return originalUrl; }
    public void setOriginalUrl(String originalUrl) { this.originalUrl = originalUrl == null ? "" : originalUrl; }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url == null ? "" : url; }

    public double getDurationSeconds() { return durationSeconds; }
    public void setDurationSeconds(double durationSeconds) { this.durationSeconds = durationSeconds; }

    public String getRawExtInf() { return rawExtInf; }
    public void setRawExtInf(String rawExtInf) { this.rawExtInf = rawExtInf; }

    public Map<String, String> getAttributes() { return attributes; }
    public List<String> getExtraTags() { return extraTags; }

    public String getAttribute(String key) { return attributes.get(key); }

    public String getGroupTitle() { return attributes.getOrDefault("group-title", ""); }
    public String getTvgName() { return attributes.getOrDefault("tvg-name", ""); }
    public String getTvgId() { return attributes.getOrDefault("tvg-id", ""); }
    public String getTvgLogo() { return attributes.getOrDefault("tvg-logo", ""); }

    public Map<String, String> getAttributesReadOnly() {
        return Collections.unmodifiableMap(attributes);
    }

    @Override
    public String toString() {
        return "M3uEntry{title='" + title + "', url='" + url + "'}";
    }
}
