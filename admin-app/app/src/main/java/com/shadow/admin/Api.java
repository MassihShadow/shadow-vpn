package com.shadow.admin;

import android.os.Handler;
import android.os.Looper;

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

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Client for the worker panel API (/api/login, /api/users ...).
 * All calls run on background threads; callbacks are posted to the main thread.
 */
public class Api {

    public interface Cb {
        void done(JSONObject ok, String err);
    }

    private interface Job {
        JSONObject run() throws Exception;
    }

    private final Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String token;

    public Api(Prefs prefs) {
        this.prefs = prefs;
        this.token = prefs.token();
    }

    /* ---------------- public async API ---------------- */

    public void login(final String user, final String pass, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("user", user);
                body.put("pass", pass);
                JSONObject res = callSync("POST", "/api/login", body, null);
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

    public void editUser(final String uuid, final String name, final double quotaGB,
                         final long days, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("op", "edit");
                body.put("name", name);
                body.put("quotaGB", quotaGB);
                body.put("days", days);
                return authCall("PATCH", "/api/users/" + uuid, body);
            }
        }, cb);
    }

    public void toggleUser(final String uuid, final Cb cb) {
        op(uuid, "toggle", cb);
    }

    public void resetUser(final String uuid, final Cb cb) {
        op(uuid, "reset", cb);
    }

    private void op(final String uuid, final String opName, final Cb cb) {
        run(new Job() {
            @Override
            public JSONObject run() throws Exception {
                JSONObject body = new JSONObject();
                body.put("op", opName);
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
                        cb.done(fok, ferr);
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
            return callSync(method, path, body, tok);
        } catch (ApiException e) {
            if (e.status == 401 && prefs.pass().length() > 0) {
                tok = relogin();
                return callSync(method, path, body, tok);
            }
            throw e;
        }
    }

    private String relogin() throws Exception {
        JSONObject body = new JSONObject();
        body.put("user", prefs.user());
        body.put("pass", prefs.pass());
        JSONObject res = callSync("POST", "/api/login", body, null);
        String t = res.optString("token", "");
        if (t.length() == 0) throw new ApiException(401, "ورود ناموفق بود");
        token = t;
        prefs.token(t);
        return t;
    }

    static class ApiException extends Exception {
        final int status;

        ApiException(int status, String msg) {
            super(msg);
            this.status = status;
        }
    }

    private JSONObject callSync(String method, String path, JSONObject body, String tok)
            throws Exception {
        HttpURLConnection c = null;
        try {
            URL url = new URL(prefs.server() + path);
            if ("https".equalsIgnoreCase(url.getProtocol())) {
                HttpsURLConnection hc = (HttpsURLConnection) url.openConnection();
                if (prefs.ipFix()) {
                    String ip = prefs.ipFixAddr();
                    if (ip.length() > 0) hc.setSSLSocketFactory(new IpFixFactory(ip));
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
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                OutputStream os = c.getOutputStream();
                os.write(data);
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

    /**
     * TLS factory for the "fallback IP" mode: the TCP dial is redirected to a
     * fixed Cloudflare anycast IP while the TLS handshake (SNI, Host, hostname
     * verification) still uses the real worker domain, exactly like the ip1/ip2
     * configs inside the VPN subscription.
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
