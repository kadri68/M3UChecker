package com.kadri.m3uchecker.core;

/** نتيجة فحص رابط بث واحد. */
public enum StreamStatus {
    /** الرابط يستجيب بنجاح عبر HTTP/HTTPS ضمن المهلة المحددة. */
    WORKING,
    /** الرابط لا يعمل: خطأ شبكة، مهلة، أو رمز حالة غير ناجح. */
    BROKEN,
    /** لا يمكن فحص الرابط لأن البروتوكول غير مدعوم (مثل rtmp، udp، rtsp). */
    UNSUPPORTED
}
