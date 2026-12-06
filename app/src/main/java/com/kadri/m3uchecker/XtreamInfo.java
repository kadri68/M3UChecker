package com.kadri.m3uchecker;

/** معلومات حساب Xtream المستخرجة من player_api.php. */
public final class XtreamInfo {
    public boolean reached;        // وصل الرد وتحليله
    public boolean authenticated;  // auth==1
    public String status = "";     // Active / Expired / Banned...
    public long expMillis = -1;    // -1 = بلا انتهاء
    public String maxConnections = "";
    public String activeConnections = "";
    public String error = "";
}
