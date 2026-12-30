package com.shadow.admin;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Client for the worker panel API v2. All calls run on background threads;
 * callbacks are posted to the main thread.
 *
 * Login connectivity in Iran: *.workers.dev DNS is poisoned on many ISPs.
 * Login tries several strategies in order and remembers the first one that
 * worked (sticky), so later calls connect straight away:
 *   1. direct (system DNS)
 *   2. DoH resolve (Cloudflare / Google) + connect via edge IP
 *   3. known anycast edge IPs
 */
public class Api {

    public interface Cb {
        void done(JSONObject ok, String err);
    }

    private interface Job {
        JSONObject run() throws Exception;
    }

    /** Known Cloudflare anycast edge IPs (same list the worker puts in subs). */
    public static final String[] EDGE_IPS = {
            "104.16.160.3", "104.17.48.3", "172.64.32.5",
            "162.159.24.5", "104.18.32.5", "141.101.115.5",
    };

    private final Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String token;
    private int stickyMode = -1; // index of the strategy that worked for login
    private String stickyIp = "";

    public Api(Prefs prefs) {
        this.prefs = prefs;
        this.token = prefs.token();
        this.stickyMode = prefs.lastMode();
        this.stickyIp = prefs.lastIp();
    }

    /* ---------------- public async API ---------------- */

    public void login(final String user, final String pass, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("user", user);
                body.put("pass", pass);
                JSONObject res = loginCall(body);
                String t = res.optString("token", "");
                if (t.length() == 0) throw new IOException("no token in response");
                token = t;
                prefs.token(t);
                return res;
            }
        }, cb);
    }

    public void getUsers(final Cb cb) {
        run(authJob("GET", "/api/users", null), cb);
    }

    public void createUser(final String name, final double quotaGB, final long days, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("name", name);
                body.put("quotaGB", quotaGB);
                body.put("days", days);
                return authCall("POST", "/api/users", body);
            }
        }, cb);
    }

    public void bulkCreate(final String prefix, final int count, final double quotaGB,
                           final long days, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("prefix", prefix);
                body.put("count", count);
                body.put("quotaGB", quotaGB);
                body.put("days", days);
                return authCall("POST", "/api/users/bulk", body);
            }
        }, cb);
    }

    public void editUser(final String uuid, final String name, final Double quotaGB,
                         final Long days, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("op", "edit");
                if (name != null) body.put("name", name);
                if (quotaGB != null) body.put("quotaGB", quotaGB.doubleValue());
                if (days != null) body.put("days", days.longValue());
                return authCall("PATCH", "/api/users/" + uuid, body);
            }
        }, cb);
    }

    /** op = toggle | reset | custom */
    public void opUser(final String uuid, final String op, final String custom, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("op", op);
                if (custom != null) body.put("custom", custom);
                return authCall("PATCH", "/api/users/" + uuid, body);
            }
        }, cb);
    }

    public void deleteUser(final String uuid, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                return authCall("DELETE", "/api/users/" + uuid, null);
            }
        }, cb);
    }

    /* ---- sub-admins (owner only) ---- */

    public void getAdmins(final Cb cb) {
        run(authJob("GET", "/api/admins", null), cb);
    }

    public void createAdmin(final String user, final String pass, final int maxProfiles,
                            final int maxQuotaGB, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("user", user);
                body.put("pass", pass);
                body.put("maxProfiles", maxProfiles);
                body.put("maxQuotaGB", maxQuotaGB);
                return authCall("POST", "/api/admins", body);
            }
        }, cb);
    }

    public void adminOp(final String user, final String op, final String pass, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("op", op);
                if (pass != null) body.put("pass", pass);
                return authCall("PATCH", "/api/admins/" + user, body);
            }
        }, cb);
    }

    public void deleteAdmin(final String user, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                return authCall("DELETE", "/api/admins/" + user, null);
            }
        }, cb);
    }

    /* ---- settings (owner only) ---- */

    public void getSettings(final Cb cb) {
        run(authJob("GET", "/api/settings", null), cb);
    }

    public void saveSettings(final String adminUser, final String adminPass, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                if (adminUser != null && adminUser.length() > 0) body.put("adminUser", adminUser);
                if (adminPass != null && adminPass.length() > 0) body.put("adminPass", adminPass);
                return authCall("PUT", "/api/settings", body);
            }
        }, cb);
    }

    public void getLog(final Cb cb) {
        run(authJob("GET", "/api/log", null), cb);
    }

    /* ---------------- internals ---------------- */

    private void run(final Job job, final Cb cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                JSONObject ok = null;
                String err = null;
                try {
                    ok = job.run();
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final JSONObject fok = ok;
                final String ferr = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            cb.done(fok, ferr);
                        } catch (Throwable t) {
                            // a UI callback bug must not take the app down
                            try {
                                android.content.Context cx = prefs.ctx();
                                CrashShield.save(cx, t);
                                CrashShield.sendAsync(cx, CrashShield.reportText(cx, t));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                });
            }
        }, "shadow-admin-api").start();
    }

    private Job authJob(final String method, final String path, final JSONObject body) {
        return new Job() {
            @Override
            public JSONObject run() throws Exception {
                return authCall(method, path, body);
            }
        };
    }

    /** Call with token; on 401 re-login once with saved credentials and retry. */
    private JSONObject authCall(String method, String path, JSONObject body) throws Exception {
        String tok = token;
        if (tok.length() == 0) tok = relogin();
        try {
            return callSync(method, path, body, tok, resolveTransport());
        } catch (ApiException e) {
            if (e.status == 401 && prefs.pass().length() > 0) {
                tok = relogin();
                return callSync(method, path, body, tok, resolveTransport());
            }
            throw e;
        }
    }

    private String relogin() throws Exception {
        JSONObject body = new JSONObject();
        body.put("user", prefs.user());
        body.put("pass", prefs.pass());
        JSONObject res = loginCall(body);
        String t = res.optString("token", "");
        if (t.length() == 0) throw new ApiException(401, "ورود ناموفق بود");
        token = t;
        prefs.token(t);
        return t;
    }

    /** Transport resolution: sticky strategy, falls back through all of them. */
    private Transport resolveTransport() throws Exception {
        String host = host();
        List<Transport> plan = new ArrayList<Transport>();
        if (stickyMode >= 0 && stickyIp.length() > 0) {
            plan.add(new Transport(stickyIp));
        }
        plan.add(new Transport(null));
        for (String ip : EDGE_IPS) {
            if (!ip.equals(stickyIp)) plan.add(new Transport(ip));
        }
        Exception last = null;
        for (Transport t : plan) {
            try {
                // cheap reachability probe with a tiny timeout; then remember it
                ping(t);
                stickyIp = t.ip == null ? "" : t.ip;
                stickyMode = t.ip == null ? 0 : 1;
                prefs.lastIp(stickyIp);
                prefs.lastMode(stickyMode);
                return t;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("هیچ مسیر اتصالی پیدا نشد");
    }

    private void ping(Transport t) throws Exception {
        JSONObject res = rawCall("POST", "/api/login",
                new JSONObject().put("user", prefs.user()).put("pass", prefs.pass()),
                null, t);
        if (!res.has("token")) throw new IOException("no token");
    }

    private String host() {
        try {
            String s = prefs.server();
            String h = android.net.Uri.parse(s).getHost();
            return h == null ? s : h;
        } catch (Exception e) {
            return prefs.server();
        }
    }

    private JSONObject loginCall(final JSONObject body) throws Exception {
        Exception last = null;
        for (Transport t : buildLoginPlan()) {
            try {
                JSONObject res = rawCall("POST", "/api/login", body, null, t);
                if (res.has("token")) {
                    stickyIp = t.ip == null ? "" : t.ip;
                    stickyMode = t.ip == null ? 0 : 1;
                    prefs.lastIp(stickyIp);
                    prefs.lastMode(stickyMode);
                    return res;
                }
                if (res.has("error")) {
                    // server reachable and answered with an application error
                    // (wrong credentials) — stop trying transports.
                    prefs.lastIp(t.ip == null ? "" : t.ip);
                    prefs.lastMode(t.ip == null ? 0 : 1);
                    throw new ApiException(401, res.optString("error", "ورود ناموفق بود"));
                }
            } catch (ApiException e) {
                throw e;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("اتصال به سرور برقرار نشد");
    }

    private List<Transport> buildLoginPlan() throws Exception {
        List<Transport> plan = new ArrayList<Transport>();
        if (stickyMode >= 0 && stickyIp.length() > 0) {
            plan.add(new Transport(stickyIp));
        }
        plan.add(new Transport(null));
        // DoH resolution first (defeats DNS poisoning), then raw edge IPs
        String host = host();
        for (String resolver : new String[]{
                "https://1.1.1.1/dns-query?name=" + host + "&type=A",
                "https://8.8.8.8/resolve?name=" + host + "&type=A",
                "https://dns.google/resolve?name=" + host + "&type=A"}) {
            try {
                String ip = dohResolve(resolver, host);
                if (ip != null && !ip.equals(stickyIp)) plan.add(new Transport(ip));
            } catch (Exception ignored) {
            }
        }
        for (String ip : EDGE_IPS) {
            if (!planContains(plan, ip)) plan.add(new Transport(ip));
        }
        return plan;
    }

    private static boolean planContains(List<Transport> plan, String ip) {
        for (Transport t : plan) if (ip.equals(t.ip)) return true;
        return false;
    }

    /** Minimal DoH GET resolver (application/dns-json). */
    private String dohResolve(String url, String host) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("accept", "application/dns-json");
        int st = c.getResponseCode();
        InputStream is = st >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = readAll(is);
        c.disconnect();
        if (st != 200) throw new IOException("doh " + st);
        JSONObject j = new JSONObject(body);
        JSONArray answers = j.optJSONArray("Answer");
        if (answers == null) throw new IOException("no answer");
        for (int i = 0; i < answers.length(); i++) {
            JSONObject a = answers.optJSONObject(i);
            if (a != null && a.optInt("type", 0) == 1) {
                return a.optString("data", "");
            }
        }
        throw new IOException("no A record");
    }

    private JSONObject callSync(String method, String path, JSONObject body, String tok,
                                 Transport t) throws Exception {
        HttpURLConnection c = null;
        try {
            URL url = new URL(prefs.server() + path);
            if ("https".equalsIgnoreCase(url.getProtocol())) {
                HttpsURLConnection hc = (HttpsURLConnection) url.openConnection();
                if (t.ip != null && t.ip.length() > 0) {
                    hc.setSSLSocketFactory(new IpFixFactory(t.ip));
                }
                c = hc;
            } else {
                c = (HttpURLConnection) url.openConnection();
            }
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestMethod(method);
            c.setRequestProperty("Accept", "application/json");
            if (tok != null) c.setRequestProperty("Authorization", "Bearer " + tok);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] d = body.toString().getBytes(StandardCharsets.UTF_8);
                OutputStream os = c.getOutputStream();
                os.write(d);
                os.flush();
                os.close();
            }
            int status = c.getResponseCode();
            InputStream is = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = readAll(is);
            JSONObject json = null;
            if (text != null && text.length() > 0) {
                try {
                    json = new JSONObject(text);
                } catch (Exception ignored) {
                }
            }
            if (status < 200 || status >= 300) {
                String msg = json != null ? json.optString("error", "") : "";
                if (msg.length() == 0) msg = "خطای سرور (کد " + status + ")";
                throw new ApiException(status, msg);
            }
            if (json == null) throw new IOException("پاسخ نامعتبر از سرور");
            return json;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Like callSync but tolerates plain-text 101/other responses and no-token. */
    private JSONObject rawCall(String method, String path, JSONObject body, String tok,
                               Transport t) throws Exception {
        return callSync(method, path, body, tok, t);
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder b = new StringBuilder();
        char[] buf = new char[4096];
        int n;
        while ((n = r.read(buf)) > 0) b.append(buf, 0, n);
        r.close();
        return b.toString();
    }

    static class ApiException extends Exception {
        final int status;

        ApiException(int status, String msg) {
            super(msg);
            this.status = status;
        }
    }

    /** transport: ip == null → normal DNS; otherwise dial the IP with real SNI. */
    static class Transport {
        final String ip;

        Transport(String ip) {
            this.ip = ip;
        }
    }

    /**
     * TLS factory for edge-IP mode: the TCP dial goes to a fixed Cloudflare
     * anycast IP while the TLS handshake (SNI, Host, verification) still uses
     * the real worker domain — exactly like the ip1/ip2 configs in the sub.
     */
    static class IpFixFactory extends SSLSocketFactory {

        private final SSLSocketFactory del = (SSLSocketFactory) SSLSocketFactory.getDefault();
        private final String ip;

        IpFixFactory(String ip) {
            this.ip = ip;
        }

        private Socket dial(String host, int port) throws IOException {
            Socket plain = new Socket();
            plain.connect(new InetSocketAddress(ip, port), 15000);
            return del.createSocket(plain, host, port, true);
        }

        @Override
        public Socket createSocket(Socket s, String host, int port, boolean autoClose)
                throws IOException {
            try {
                s.close();
            } catch (Exception ignored) {
            }
            return dial(host, port);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return dial(host, port);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
                throws IOException {
            return dial(host, port);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return dial(ip, port);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress,
                                   int localPort) throws IOException {
            return dial(ip, port);
        }

        @Override
        public Socket createSocket() throws IOException {
            return del.createSocket();
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return del.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return del.getSupportedCipherSuites();
        }
    }
}
