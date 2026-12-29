package com.shadow.admin;

import org.json.JSONObject;

/** One sub-admin row from /api/admins. */
public class SubAdmin {

    public String user;
    public int maxProfiles;
    public int maxQuotaGb;
    public boolean enabled;
    public long createdTs;

    public static SubAdmin from(JSONObject o) {
        SubAdmin a = new SubAdmin();
        a.user = o.optString("user", "");
        a.maxProfiles = o.optInt("max_profiles", 0);
        a.maxQuotaGb = o.optInt("max_quota_gb", 0);
        a.enabled = o.optInt("enabled", 1) == 1;
        a.createdTs = o.optLong("created_ts", 0);
        return a;
    }
}
