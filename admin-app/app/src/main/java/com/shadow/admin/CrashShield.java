package com.shadow.admin;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/**
 * Crash shield: saves fatal reports to a file, sends them to the worker
 * (/api/crash) and lets MainActivity show a friendly error screen instead of
 * silently force-closing. The report tells us exactly where the app died on
 * the user's device so the next build can fix the real cause.
 */
public final class CrashShield {

    public static final String FILE = "crash_report.txt";
    private static final AtomicBoolean busy = new AtomicBoolean(false);

    private CrashShield() {
    }

    /* ---------------- info helpers ---------------- */

    public static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static String device() {
        return android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + " — Android " + android.os.Build.VERSION.RELEASE
                + " (API " + android.os.Build.VERSION.SDK_INT + ")";
    }

    public static String stack(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    public static String reportText(Context c, Throwable t) {
        return "Shadow Admin v" + versionName(c)
                + "\n" + device()
                + "\n\n" + stack(t);
    }

    /* ---------------- pending report file ---------------- */

    public static synchronized void save(Context c, Throwable t) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
            fo.write(reportText(c, t).getBytes(StandardCharsets.UTF_8));
            fo.close();
        } catch (Exception ignored) {
        }
    }

    public static synchronized String pending(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (!f.exists() || f.length() == 0) return "";
            BufferedReader r = new BufferedReader(new FileReader(f));
            StringBuilder b = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) b.append(buf, 0, n);
            r.close();
            String report = b.toString();
            // The report belongs to an older build (app was updated since the
            // crash happened) — its cause is already fixed, so drop it instead
            // of trapping the freshly updated app on the crash screen.
            if (!report.startsWith("Shadow Admin v" + versionName(c))) {
                clearPending(c);
                return "";
            }
            return report;
        } catch (Exception e) {
            return "";
        }
    }

    public static synchronized void clearPending(Context c) {
        try {
            new File(c.getFilesDir(), FILE).delete();
        } catch (Exception ignored) {
        }
    }

    /* ---------------- send ---------------- */

    /** Fire-and-forget send on a daemon thread. */
    public static void sendAsync(Context c, String report) {
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                sendNow(app, report);
                clearPending(app);
            } catch (Exception ignored) {
            }
        }, "shadow-crash-report");
        t.setDaemon(true);
        t.start();
    }

    /** Direct first, then known Cloudflare edge IPs (Iran DNS poisoning). */
    public static void sendNow(Context c, String report) throws Exception {
        if (!busy.compareAndSet(false, true)) return;
        try {
            Prefs p = new Prefs(c);
            JSONObject body = new JSONObject();
            body.put("app", "admin");
            body.put("version", versionName(c));
            body.put("device", device());
            body.put("stack", report.length() > 7900 ? report.substring(0, 7900) : report);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            Exception last = null;
            String[] targets = {null, "104.16.160.3", "104.17.48.3", "172.64.32.5"};
            for (String ip : targets) {
                try {
                    post(p.server() + "/api/crash", data, ip);
                    return;
                } catch (Exception e) {
                    last = e;
                }
            }
            if (last != null) throw last;
        } finally {
            busy.set(false);
        }
    }

    private static void post(String urlStr, byte[] data, String ip) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            if (ip != null && c instanceof HttpsURLConnection) {
                ((HttpsURLConnection) c).setSSLSocketFactory(new Api.IpFixFactory(ip));
            }
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setDoOutput(true);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            c.getResponseCode();
        } finally {
            c.disconnect();
        }
    }

    /* ---------------- global uncaught handler ---------------- */

    /** Install in Application.onCreate so even attach-time crashes are recorded. */
    public static void install(android.app.Application app) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                save(app, throwable);
                sendAsync(app, reportText(app, throwable));
            } catch (Exception ignored) {
            }
            if (prev != null) prev.uncaughtException(thread, throwable);
        });
    }
}
