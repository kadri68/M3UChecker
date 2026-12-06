package com.kadri.m3uchecker.core;

/** بيانات اعتماد سيرفر Xtream المستخرجة من رابط قائمة. */
public final class XtreamCredentials {
    public final String server;    // http://host:port (+مسار أساسي إن وُجد)
    public final String username;
    public final String password;

    public XtreamCredentials(String server, String username, String password) {
        this.server = server;
        this.username = username;
        this.password = password;
    }

    @Override
    public String toString() {
        return "XtreamCredentials{server='" + server + "', username='" + username + "'}";
    }
}
