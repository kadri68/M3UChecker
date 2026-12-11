package com.kadri.m3uchecker;

/** معلومات حساب Xtream المستخرجة من player_api.php. */
public final class XtreamInfo {
    // الحساب (user_info)
    public boolean reached;          // وصل الرد وتحليله JSON بنجاح
    public boolean authenticated;    // auth==1
    public String status = "";       // Active / Expired / Banned...
    public boolean noExpiry = true;  // بلا انتهاء مؤكد (exp_date null/0/unlimited/فارغ)
    public boolean expiryUnknown;    // exp_date موجود لكن تعذّر تحليله
    public long expMillis = -1;      // -1 = بلا انتهاء؛ وإلا ميلي-ثانية Unix
    public String rawExpDate = "";   // القيمة الخام لـ exp_date
    public String maxConnections = "";
    public String activeConnections = "";
    public String isTrial = "";
    // معلومات السيرفر (server_info)
    public String serverUrl = "";
    public String serverPort = "";
    public String serverProtocol = "";
    public String timezone = "";
    // تشخيص
    public String error = "";        // سبب الفشل بوضوح

    public boolean active() {
        return authenticated
                && !"Expired".equalsIgnoreCase(status)
                && !"Banned".equalsIgnoreCase(status)
                && !(!noExpiry && expMillis >= 0 && expMillis <= System.currentTimeMillis());
    }
}
