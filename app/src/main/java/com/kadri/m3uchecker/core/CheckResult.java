package com.kadri.m3uchecker.core;

/** نتيجة فحص رابط بث واحد. */
public final class CheckResult {
    private final StreamStatus status;
    private final int httpCode;      // -1 إذا لم يُستلم أي رد HTTP
    private final String finalUrl;   // الرابط بعد اتباع إعادة التوجيه (أو الرابط الأصلي)
    private final long elapsedMillis;
    private final String message;    // رسالة تفصيلية للتشخيص

    public CheckResult(StreamStatus status, int httpCode, String finalUrl,
                       long elapsedMillis, String message) {
        this.status = status;
        this.httpCode = httpCode;
        this.finalUrl = finalUrl;
        this.elapsedMillis = elapsedMillis;
        this.message = message == null ? "" : message;
    }

    public StreamStatus getStatus() { return status; }
    public int getHttpCode() { return httpCode; }
    public String getFinalUrl() { return finalUrl; }
    public long getElapsedMillis() { return elapsedMillis; }
    public String getMessage() { return message; }

    public boolean isWorking() { return status == StreamStatus.WORKING; }

    @Override
    public String toString() {
        return "CheckResult{" + status + ", http=" + httpCode
                + ", elapsed=" + elapsedMillis + "ms, msg='" + message + "'}";
    }
}
