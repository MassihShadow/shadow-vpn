package com.shadow.admin;

import android.content.Context;
import android.content.SharedPreferences;

/** Small SharedPreferences wrapper for panel settings. */
public class Prefs {

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("shadow_admin", Context.MODE_PRIVATE);
    }

    public String server() {
        return sp.getString("server", "https://cf-vless.massih.workers.dev");
    }

    public void server(String v) {
        sp.edit().putString("server", v).apply();
    }

    public String user() {
        return sp.getString("user", "shadow");
    }

    public void user(String v) {
        sp.edit().putString("user", v).apply();
    }

    public String pass() {
        return sp.getString("pass", "");
    }

    public void pass(String v) {
        sp.edit().putString("pass", v).apply();
    }

    public String token() {
        return sp.getString("token", "");
    }

    public void token(String v) {
        sp.edit().putString("token", v).apply();
    }

    public boolean ipFix() {
        return sp.getBoolean("ipfix", false);
    }

    public void ipFix(boolean v) {
        sp.edit().putBoolean("ipfix", v).apply();
    }

    public String ipFixAddr() {
        return sp.getString("ipfix_addr", "104.16.160.3");
    }

    public void ipFixAddr(String v) {
        sp.edit().putString("ipfix_addr", v).apply();
    }

    public void logout() {
        sp.edit().remove("token").apply();
    }
}
