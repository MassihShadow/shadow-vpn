package com.shadow.admin;

/** Persian digits + human formatting helpers. */
public final class Fa {

    private static final char[] D = {'۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'};

    private Fa() {
    }

    public static String d(String s) {
        if (s == null || s.length() == 0) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c >= '0' && c <= '9' ? D[c - '0'] : c);
        }
        return b.toString();
    }

    public static String d(long v) {
        return d(Long.toString(v));
    }

    public static String bytes(long v) {
        if (v < 0) v = 0;
        if (v < 1024) return d(v) + " بایت";
        double kb = v / 1024.0;
        if (kb < 1024) return d(one(kb)) + " کیلوبایت";
        double mb = kb / 1024.0;
        if (mb < 1024) return d(one(mb)) + " مگابایت";
        double gb = mb / 1024.0;
        return d(one(gb)) + " گیگابایت";
    }

    private static String one(double x) {
        if (x >= 100) return Long.toString(Math.round(x));
        return String.format(java.util.Locale.US, "%.1f", x);
    }

    public static String remaining(long expiryTs) {
        long ms = expiryTs - System.currentTimeMillis();
        if (ms <= 0) return "منقضی شده";
        long min = ms / 60000;
        if (min < 1) return "کمتر از یک دقیقه باقی‌مانده";
        if (min < 60) return d(min) + " دقیقه باقی‌مانده";
        long h = min / 60;
        if (h < 48) return d(h) + " ساعت باقی‌مانده";
        return d(h / 24) + " روز باقی‌مانده";
    }

    public static String date(long ts) {
        if (ts <= 0) return "بدون انقضا";
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ts);
        int gy = c.get(java.util.Calendar.YEAR);
        int gm = c.get(java.util.Calendar.MONTH) + 1;
        int gd = c.get(java.util.Calendar.DAY_OF_MONTH);
        int[] j = Jalali.toJalali(gy, gm, gd);
        return d(pad(j[0]) + "/" + pad(j[1]) + "/" + pad(j[2]));
    }

    private static String pad(int n) {
        return n < 10 ? "0" + n : Integer.toString(n);
    }
}
