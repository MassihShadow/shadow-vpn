package com.shadow.admin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;

/** Profile row + helpers (models one /api/users entry). */
public class Profile {

    public String uuid;
    public String name;
    public long quotaBytes;
    public long usedBytes;
    public long expiryTs;
    public long createdTs;
    public String createdBy;
    public String custom;
    public boolean enabled;

    public static Profile from(JSONObject o) {
        Profile p = new Profile();
        p.uuid = o.optString("uuid", "");
        p.name = o.optString("name", "");
        p.quotaBytes = o.optLong("quota_bytes", 0);
        p.usedBytes = o.optLong("used_bytes", 0);
        p.expiryTs = o.optLong("expiry_ts", 0);
        p.createdTs = o.optLong("created_ts", 0);
        p.createdBy = o.optString("created_by", "");
        p.custom = o.optString("custom", "");
        p.enabled = o.optInt("enabled", 1) == 1;
        return p;
    }

    public String status() {
        long now = System.currentTimeMillis();
        if (!enabled) return "disabled";
        if (expiryTs > 0 && now > expiryTs) return "expired";
        if (quotaBytes > 0 && usedBytes >= quotaBytes) return "quota";
        return "active";
    }

    /** one vless:// link */
    public String vlessLink(String host) {
        String p = "encryption=none&security=tls&sni=" + host
                + "&fp=chrome&type=ws&host=" + host + "&path=%2F%3Fed%3D2560";
        return "vless://" + uuid + "@" + host + ":443?" + p + "#" + MainActivity.encComp(name);
    }

    /** one vmess:// link (base64 json) */
    public String vmessLink(String host) {
        try {
            JSONObject j = new JSONObject();
            j.put("v", "2");
            j.put("ps", name);
            j.put("add", host);
            j.put("port", "443");
            j.put("id", uuid);
            j.put("aid", "0");
            j.put("scy", "auto");
            j.put("net", "ws");
            j.put("type", "none");
            j.put("host", host);
            j.put("path", "/vmess?ed=2560");
            j.put("tls", "tls");
            j.put("sni", host);
            j.put("fp", "chrome");
            return "vmess://" + MainActivity.b64(j.toString());
        } catch (Exception e) {
            return "";
        }
    }

    /** one trojan:// link (password = uuid) */
    public String trojanLink(String host) {
        String p = "security=tls&sni=" + host
                + "&fp=chrome&type=ws&host=" + host + "&path=%2Ftrojan%3Fed%3D2560";
        return "trojan://" + uuid + "@" + host + ":443?" + p + "#" + MainActivity.encComp(name);
    }

    /** subscription url */
    public String subLink(String host) {
        return "https://" + host + "/sub/" + uuid;
    }

    /** sha-256 hex of a string (for the local PIN). */
    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
