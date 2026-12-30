package com.shadow.admin;

import android.content.Context;
import android.content.SharedPreferences;

/** Small SharedPreferences wrapper for panel settings. */
public class Prefs {

    private final SharedPreferences sp;
    private final Context ctx;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("shadow_admin", Context.MODE_PRIVATE);
        ctx = c.getApplicationContext();
    }

    /** app context for background helpers (crash reporting). */
    public Context ctx() {
        return ctx;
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

    /** last working transport: mode 0 = direct, 1 = edge-ip; ip = edge ip used */
    public int lastMode() {
        return sp.getInt("last_mode", -1);
    }

    public void lastMode(int v) {
        sp.edit().putInt("last_mode", v).apply();
    }

    public String lastIp() {
        return sp.getString("last_ip", "");
    }

    public void lastIp(String v) {
        sp.edit().putString("last_ip", v).apply();
    }

    /** local app PIN (empty = no pin). Stored as sha-256 hex. */
    public String pinHash() {
        return sp.getString("pin_hash", "");
    }

    public void pinHash(String v) {
        sp.edit().putString("pin_hash", v).apply();
    }

    /** remembered panel role: "owner" / "sub" */
    public String role() {
        return sp.getString("role", "owner");
    }

    public void role(String v) {
        sp.edit().putString("role", v).apply();
    }

    /** list sort mode: 0=newest, 1=expiring soon, 2=most used */
    public int sortMode() {
        return sp.getInt("sort", 0);
    }

    public void sortMode(int v) {
        sp.edit().putInt("sort", v).apply();
    }

    /** list filter: 0=all, 1=active, 2=disabled, 3=expiring soon, 4=quota done */
    public int filterMode() {
        return sp.getInt("filter", 0);
    }

    public void filterMode(int v) {
        sp.edit().putInt("filter", v).apply();
    }

    /** protocols included when generating single links (bitmask: 1 vless, 2 vmess, 4 trojan) */
    public int protocols() {
        return sp.getInt("protocols", 7);
    }

    public void protocols(int v) {
        sp.edit().putInt("protocols", v).apply();
    }

    public void logout() {
        sp.edit().remove("token").apply();
    }

    /** wipe all stored state (used by the crash screen reset button). */
    public void reset() {
        sp.edit().clear().apply();
    }
}
