package com.shadow.admin;

import org.json.JSONObject;

/** One profile row from /api/users. */
public class Profile {

    public String uuid;
    public String name;
    public long quotaBytes;
    public long usedBytes;
    public long expiryTs;
    public long createdTs;
    public boolean enabled;

    public static Profile from(JSONObject o) {
        Profile p = new Profile();
        p.uuid = o.optString("uuid", "");
        p.name = o.optString("name", "");
        p.quotaBytes = o.optLong("quota_bytes", 0);
        p.usedBytes = o.optLong("used_bytes", 0);
        p.expiryTs = o.optLong("expiry_ts", 0);
        p.createdTs = o.optLong("created_ts", 0);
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
}
