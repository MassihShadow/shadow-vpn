package com.shadow.admin;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import io.nayuki.qrcodegen.QrCode;

public class MainActivity extends Activity {

    private static final String DEFAULT_SERVER = "https://cf-vless.massih.workers.dev";

    private static final int[] STATUS_COLORS = {
            Color.parseColor("#22C55E"), // فعال
            Color.parseColor("#8A94A6"), // غیرفعال
            Color.parseColor("#F59E0B"), // منقضی
            Color.parseColor("#EF4444"), // اتمام حجم
    };
    private static final String[] STATUS_LABELS = {"فعال", "غیرفعال", "منقضی", "اتمام حجم"};
    private static final String[] FILTER_LABELS = {"همه", "فعال", "غیرفعال", "نزدیک انقضا", "تمام‌شده"};

    private static final String[] SORT_LABELS = {
            "مرتب‌سازی: جدیدترین", "مرتب‌سازی: نزدیک انقضا", "مرتب‌سازی: بیشترین مصرف"};

    private Prefs prefs;
    private Api api;

    private View loginView, mainView, pinView;
    private EditText etServer, etUser, etPass, etPin1, etPin2;
    private TextView tvPinTitle, tvServer, tvRole, tvCount, tvEmpty, btnSort;
    private EditText etSearch;
    private TextView[] filterChips = new TextView[5];
    private ListView list;
    private ProgressBar progress;
    private LinearLayout chipsRow;
    private TextView btnAdmins, btnSettings;

    private final List<Profile> all = new ArrayList<>();
    private final List<Profile> shown = new ArrayList<>();
    private Adapter adapter;
    private String masterUuid = "", masterName = "";
    private boolean isOwner = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            boot(false);
        } catch (Throwable t) {
            CrashShield.save(this, t);
            showCrashScreen(CrashShield.reportText(this, t), true);
        }
    }

    private void boot(boolean skipCrashCheck) {
        if (!skipCrashCheck) {
            String prev = CrashShield.pending(this);
            if (prev.length() > 0) {
                showCrashScreen(prev, true);
                return;
            }
        }
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);
        api = new Api(prefs);

        loginView = findViewById(R.id.viewLogin);
        mainView = findViewById(R.id.viewMain);
        pinView = findViewById(R.id.viewPin);
        etServer = findViewById(R.id.etServer);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        etPin1 = findViewById(R.id.etPin1);
        etPin2 = findViewById(R.id.etPin2);
        tvPinTitle = findViewById(R.id.tvPinTitle);
        tvServer = findViewById(R.id.tvServer);
        tvRole = findViewById(R.id.tvRole);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        btnSort = findViewById(R.id.btnSort);
        etSearch = findViewById(R.id.etSearch);
        list = findViewById(R.id.list);
        progress = findViewById(R.id.progress);
        chipsRow = findViewById(R.id.chipsRow);
        btnAdmins = findViewById(R.id.btnAdmins);
        btnSettings = findViewById(R.id.btnSettings);

        filterChips[0] = findViewById(R.id.chipAll);
        filterChips[1] = findViewById(R.id.chipActive);
        filterChips[2] = findViewById(R.id.chipDisabled);
        filterChips[3] = findViewById(R.id.chipExpiring);
        filterChips[4] = findViewById(R.id.chipDone);

        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> openDetail(shown.get(pos)));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });
        for (int i = 0; i < filterChips.length; i++) {
            final int fi = i;
            filterChips[i].setOnClickListener(v -> {
                prefs.filterMode(fi);
                styleChips();
                applyFilter();
            });
        }

        findViewById(R.id.btnLogin).setOnClickListener(v -> doLogin());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> loadUsers());
        findViewById(R.id.btnAdd).setOnClickListener(v -> openForm(null));
        findViewById(R.id.btnBulk).setOnClickListener(v -> openBulk());
        findViewById(R.id.btnLogout).setOnClickListener(v -> confirm("از پنل خارج می‌شوی؟", (Runnable) () -> {
            prefs.logout();
            showLogin();
        }));
        findViewById(R.id.btnMasterCopy).setOnClickListener(v -> copy(masterSub()));
        findViewById(R.id.btnMasterShare).setOnClickListener(v -> share(masterSub()));
        findViewById(R.id.btnMasterQr).setOnClickListener(v -> showQr(masterSub(), "لینک ادمین"));
        btnAdmins.setOnClickListener(v -> openAdmins());
        btnSettings.setOnClickListener(v -> openSettings());
        btnSort.setOnClickListener(v -> {
            prefs.sortMode((prefs.sortMode() + 1) % SORT_LABELS.length);
            applyFilter();
        });

        findViewById(R.id.btnPinOk).setOnClickListener(v -> checkPin());
        findViewById(R.id.btnPinCancel).setOnClickListener(v -> finish());

        String pin = prefs.pinHash();
        if (prefs.token().length() > 0 && prefs.pass().length() > 0) {
            if (pin.length() > 0) showPin(false);
            else showMain();
        } else {
            showLogin();
        }
    }

    /* ---------------- crash screen ---------------- */

    /**
     * Programmatic error screen (no XML inflate) shown instead of force-closing.
     * The report can be sent to the server, copied, or the app state reset.
     */
    private void showCrashScreen(String report, boolean canContinue) {
        try {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(Color.parseColor("#0B0A1F"));
            root.setPadding(dp(20), dp(20), dp(20), dp(20));

            TextView title = new TextView(this);
            title.setText("Shadow Admin\nیک خطای غیرمنتظره رخ داد");
            title.setTextColor(Color.parseColor("#EAE8FA"));
            title.setTextSize(18);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            root.addView(title);

            TextView sub = new TextView(this);
            sub.setText("گزارش خطا پایین آمده. با دکمه «ارسال گزارش» می‌توانی آن را برای سرور بفرستی تا سریع فیکس شود.");
            sub.setTextColor(Color.parseColor("#9E9BC2"));
            sub.setTextSize(13);
            sub.setPadding(0, dp(10), 0, dp(10));
            root.addView(sub);

            ScrollView sv = new ScrollView(this);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            svLp.setMargins(0, dp(6), 0, dp(6));
            sv.setLayoutParams(svLp);
            TextView tv = new TextView(this);
            tv.setText(report);
            tv.setTextColor(Color.parseColor("#EAE8FA"));
            tv.setTextSize(11);
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            sv.addView(tv);
            root.addView(sv);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);
            root.addView(row);

            Button btnSend = crashBtn("ارسال گزارش", "#8B5CF6");
            Button btnCopy = crashBtn("کپی", "#221D49");
            row.addView(btnSend);
            row.addView(btnCopy);

            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setPadding(0, dp(8), 0, 0);
            root.addView(row2);

            Button btnReset = crashBtn("پاک‌سازی کامل اپ", "#3A1D2E");
            row2.addView(btnReset);

            if (canContinue) {
                Button btnGo = crashBtn("ادامه به برنامه", "#1B1743");
                row2.addView(btnGo);
                btnGo.setOnClickListener(v -> {
                    CrashShield.clearPending(this);
                    recreate();
                });
            }

            btnSend.setOnClickListener(v -> {
                btnSend.setEnabled(false);
                btnSend.setText("در حال ارسال…");
                final String rep = report;
                new Thread(() -> {
                    String res;
                    try {
                        CrashShield.sendNow(this, rep);
                        CrashShield.clearPending(this);
                        res = "گزارش ارسال شد — ممنون";
                    } catch (Exception e) {
                        res = "ارسال نشد (اینترنت/سرور): " + e.getMessage();
                    }
                    final String fres = res;
                    runOnUiThread(() -> {
                        btnSend.setEnabled(true);
                        btnSend.setText("ارسال گزارش");
                        Toast.makeText(this, fres, Toast.LENGTH_LONG).show();
                    });
                }, "shadow-crash-ui").start();
            });

            btnCopy.setOnClickListener(v -> {
                try {
                    Object cmSys = getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (cmSys instanceof android.content.ClipboardManager) {
                        ((android.content.ClipboardManager) cmSys).setPrimaryClip(
                                android.content.ClipData.newPlainText("shadow-crash", report));
                        Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "کپی نشد", Toast.LENGTH_SHORT).show();
                }
            });

            btnReset.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setMessage("همه اطلاعات اپ (سرور، رمز، PIN) پاک شود و برنامه از صفر شروع شود؟")
                    .setPositiveButton("پاک‌سازی", (d, w) -> {
                        try {
                            prefs.reset();
                        } catch (Exception ignored) {
                        }
                        CrashShield.clearPending(this);
                        recreate();
                    })
                    .setNegativeButton("انصراف", null)
                    .show());

            setContentView(root);
        } catch (Throwable t2) {
            // even the crash screen failed — fall back to plain text
            try {
                TextView tv = new TextView(this);
                tv.setText(report);
                tv.setTextIsSelectable(true);
                tv.setTextSize(11);
                setContentView(tv);
            } catch (Throwable ignored) {
            }
        }
    }

    private Button crashBtn(String label, String color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.parseColor("#EAE8FA"));
        b.setTextSize(13);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor(color));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /* ---------------- screens ---------------- */

    private void showLogin() {
        loginView.setVisibility(View.VISIBLE);
        mainView.setVisibility(View.GONE);
        pinView.setVisibility(View.GONE);
        etServer.setText(prefs.server().length() > 0 ? prefs.server() : DEFAULT_SERVER);
        // first launch convenience: the owner asked for shadow / shadow defaults
        etUser.setText(prefs.user().length() > 0 ? prefs.user() : "shadow");
        etPass.setText(prefs.pass().length() > 0 ? prefs.pass() : "shadow");
    }

    private void showPin(boolean setting) {
        pinView.setVisibility(View.VISIBLE);
        mainView.setVisibility(View.GONE);
        loginView.setVisibility(View.GONE);
        tvPinTitle.setText(setting ? "یک PIN چهاررقمی انتخاب کن" : "PIN را وارد کن");
        etPin1.setText("");
        etPin2.setText("");
        etPin2.setVisibility(setting ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnPinCancel).setVisibility(setting ? View.VISIBLE : View.GONE);
    }

    private void showMain() {
        loginView.setVisibility(View.GONE);
        pinView.setVisibility(View.GONE);
        mainView.setVisibility(View.VISIBLE);
        tvServer.setText(host());
        boolean owner = "owner".equals(prefs.role());
        isOwner = owner;
        tvRole.setText(owner ? "ادمین اصلی" : "نماینده");
        tvRole.setBackgroundResource(owner ? R.drawable.badge_owner : R.drawable.badge_sub);
        btnAdmins.setVisibility(owner ? View.VISIBLE : View.GONE);
        findViewById(R.id.masterCard).setVisibility(owner ? View.VISIBLE : View.GONE);
        styleChips();
        loadUsers();
    }

    private void styleChips() {
        int sel = prefs.filterMode();
        for (int i = 0; i < filterChips.length; i++) {
            TextView c = filterChips[i];
            c.setText(FILTER_LABELS[i]);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            if (i == sel) {
                bg.setColor(Color.parseColor("#8B5CF6"));
                c.setTextColor(Color.parseColor("#140E33"));
            } else {
                bg.setColor(Color.parseColor("#221D49"));
                c.setTextColor(Color.parseColor("#9E9BC2"));
            }
            c.setBackground(bg);
        }
    }

    private void busy(boolean on) {
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void confirm(String msg, final Runnable ok) {
        new AlertDialog.Builder(this)
                .setMessage(msg)
                .setPositiveButton("بله", (d, w) -> ok.run())
                .setNegativeButton("انصراف", null)
                .show();
    }

    /* ---------------- pin ---------------- */

    private void checkPin() {
        String pin = prefs.pinHash();
        String entered = Profile.sha256(etPin1.getText().toString().trim());
        if (entered.length() > 0 && entered.equals(pin)) {
            showMain();
        } else {
            toast("PIN اشتباه است");
        }
    }

    /* ---------------- login ---------------- */

    static String normServer(String s) {
        s = s == null ? "" : s.trim();
        if (s.length() == 0) return "";
        if (!s.matches("(?i)^https?://.*")) s = "https://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private String host() {
        try {
            String h = Uri.parse(prefs.server()).getHost();
            return h == null ? prefs.server() : h;
        } catch (Exception e) {
            return prefs.server();
        }
    }

    private void doLogin() {
        final String server = normServer(etServer.getText().toString());
        if (server.length() == 0) {
            toast("آدرس سرور را وارد کن");
            return;
        }
        final String u = etUser.getText().toString().trim();
        final String p = etPass.getText().toString();
        if (u.length() == 0 || p.length() == 0) {
            toast("نام کاربری و رمز را وارد کن");
            return;
        }
        prefs.server(server);
        prefs.user(u);
        prefs.pass(p);
        busy(true);
        api.login(u, p, (res, err) -> {
            busy(false);
            if (err != null) {
                toast("ورود ناموفق: " + err);
                return;
            }
            prefs.role(res.optString("role", "owner"));
            prefs.token(res.optString("token", ""));
            showMain();
        });
    }

    /* ---------------- data ---------------- */

    private void loadUsers() {
        busy(true);
        api.getUsers((res, err) -> {
            busy(false);
            if (err != null) {
                toast("خطا: " + err);
                return;
            }
            isOwner = "owner".equals(res.optString("role", "owner"));
            prefs.role(res.optString("role", "owner"));
            masterUuid = res.optString("master", "");
            masterName = res.optString("masterName", "");
            all.clear();
            JSONArray arr = res.optJSONArray("users");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) all.add(Profile.from(o));
                }
            }
            applyFilter();
        });
    }

    private void applyFilter() {
        String q = etSearch.getText().toString().trim().toLowerCase();
        int filter = prefs.filterMode();
        int sort = prefs.sortMode();
        shown.clear();
        long soon = System.currentTimeMillis() + 7L * 86400000;
        for (Profile p : all) {
            if (q.length() > 0 && !p.name.toLowerCase().contains(q)) continue;
            String st = p.status();
            if (filter == 1 && !"active".equals(st)) continue;
            if (filter == 2 && !"disabled".equals(st)) continue;
            if (filter == 3 && !(p.expiryTs > 0 && p.expiryTs < soon && !"disabled".equals(st))) continue;
            if (filter == 4 && !"quota".equals(st)) continue;
            shown.add(p);
        }
        Comparator<Profile> cmp;
        if (sort == 1) {
            cmp = (a, b) -> Long.compare(a.expiryTs == 0 ? Long.MAX_VALUE : a.expiryTs,
                    b.expiryTs == 0 ? Long.MAX_VALUE : b.expiryTs);
        } else if (sort == 2) {
            cmp = (a, b) -> Long.compare(b.usedBytes, a.usedBytes);
        } else {
            cmp = (a, b) -> Long.compare(b.createdTs, a.createdTs);
        }
        Collections.sort(shown, cmp);
        btnSort.setText(SORT_LABELS[sort]);
        tvCount.setText(Fa.d(shown.size()) + " پروفایل");
        tvEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private String masterSub() {
        return masterUuid.length() > 0
                ? "https://" + host() + "/sub/" + masterUuid : "";
    }

    /* ---------------- links / share ---------------- */

    static String encComp(String s) {
        try {
            String r = java.net.URLEncoder.encode(s, "UTF-8");
            r = r.replace("+", "%20").replace("%21", "!").replace("%27", "'")
                    .replace("%28", "(").replace("%29", ")").replace("%7E", "~");
            return r;
        } catch (Exception e) {
            return s;
        }
    }

    static String b64(String s) {
        return android.util.Base64.encodeToString(s.getBytes(), android.util.Base64.NO_WRAP);
    }

    private void copy(String text) {
        if (text == null || text.length() == 0) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("shadow", text));
        toast("کپی شد");
    }

    private void share(String text) {
        if (text == null || text.length() == 0) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, "اشتراک‌گذاری"));
    }

    private void showQr(String text, String title) {
        if (text == null || text.length() == 0) return;
        try {
            QrCode qr = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
            int scale = 8;
            int size = (qr.size + 2) * scale;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    boolean black = qr.getModule(x / scale - 1, y / scale - 1);
                    bmp.setPixel(x, y, black ? Color.BLACK : Color.WHITE);
                }
            }
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setPadding(dp(8), dp(8), dp(8), dp(8));
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(iv)
                    .setPositiveButton("بستن", null)
                    .show();
        } catch (Exception e) {
            toast("QR ساخته نشد: " + e.getMessage());
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    /* ---------------- add / edit form ---------------- */

    private void openForm(final Profile p) {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_form, null);
        final EditText etName = v.findViewById(R.id.etFName);
        final EditText etQuota = v.findViewById(R.id.etFQuota);
        final EditText etDays = v.findViewById(R.id.etFDays);
        if (p != null) {
            etName.setText(p.name);
            if (p.quotaBytes > 0) {
                double gb = p.quotaBytes / 1e9;
                etQuota.setText(gb == Math.floor(gb)
                        ? String.valueOf((long) gb) : String.valueOf(gb));
            }
            if (p.expiryTs > 0) {
                long remain = p.expiryTs - System.currentTimeMillis();
                if (remain > 0) {
                    long d = (long) Math.ceil(remain / 86400000.0);
                    etDays.setText(String.valueOf(Math.max(d, 1)));
                }
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(p == null ? "پروفایل جدید" : "ویرایش پروفایل")
                .setView(v)
                .setPositiveButton(p == null ? "ساخت" : "ذخیره", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.length() == 0) {
                        toast("نام پروفایل لازم است");
                        return;
                    }
                    double q = 0, days = 0;
                    try {
                        String qs = etQuota.getText().toString().trim();
                        if (qs.length() > 0) q = Double.parseDouble(qs);
                        String ds = etDays.getText().toString().trim();
                        if (ds.length() > 0) days = Double.parseDouble(ds);
                    } catch (Exception ignored) {
                    }
                    if (q < 0 || days < 0) {
                        toast("مقدار نامعتبر است");
                        return;
                    }
                    if (p == null) {
                        busy(true);
                        api.createUser(name, q, (long) days, (res, err) -> {
                            busy(false);
                            if (err != null) {
                                toast("خطا: " + err);
                                return;
                            }
                            toast("پروفایل ساخته شد");
                            loadUsers();
                            JSONObject uo = res.optJSONObject("user");
                            if (uo != null) openDetail(Profile.from(uo));
                        });
                    } else {
                        busy(true);
                        api.editUser(p.uuid, name, q, (long) days, (res, err) -> {
                            busy(false);
                            if (err != null) {
                                toast("خطا: " + err);
                                return;
                            }
                            toast("ذخیره شد");
                            loadUsers();
                        });
                    }
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    /* ---------------- bulk create ---------------- */

    private void openBulk() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_bulk, null);
        final EditText etPrefix = v.findViewById(R.id.etBPrefix);
        final EditText etCount = v.findViewById(R.id.etBCount);
        final EditText etQuota = v.findViewById(R.id.etBQuota);
        final EditText etDays = v.findViewById(R.id.etBDays);
        new AlertDialog.Builder(this)
                .setTitle("ساخت گروهی پروفایل")
                .setView(v)
                .setPositiveButton("ساخت", (d, w) -> {
                    String prefix = etPrefix.getText().toString().trim();
                    int countTmp = 0;
                    double q = 0, days = 0;
                    try {
                        countTmp = Integer.parseInt(etCount.getText().toString().trim());
                        q = Double.parseDouble(etQuota.getText().toString().trim());
                        days = Double.parseDouble(etDays.getText().toString().trim());
                    } catch (Exception ignored) {
                    }
                    final int count = countTmp;
                    if (prefix.length() == 0 || count < 1 || count > 50 || q < 0 || days < 0) {
                        toast("مقادیر نامعتبر است");
                        return;
                    }
                    busy(true);
                    api.bulkCreate(prefix, count, q, (long) days, (res, err) -> {
                        busy(false);
                        if (err != null) {
                            toast("خطا: " + err);
                            return;
                        }
                        toast(Fa.d(count) + " پروفایل ساخته شد");
                        loadUsers();
                    });
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    /* ---------------- detail dialog ---------------- */

    static int statusIndex(Profile p) {
        String s = p.status();
        if (s.equals("disabled")) return 1;
        if (s.equals("expired")) return 2;
        if (s.equals("quota")) return 3;
        return 0;
    }

    private String infoText(Profile p) {
        StringBuilder b = new StringBuilder();
        b.append("مصرف: ").append(Fa.bytes(p.usedBytes));
        if (p.quotaBytes > 0) {
            b.append(" از ").append(Fa.bytes(p.quotaBytes));
            long pc = Math.round(p.usedBytes * 100.0 / p.quotaBytes);
            b.append(" (").append(Fa.d(pc)).append("٪)");
        } else {
            b.append(" — نامحدود");
        }
        b.append('\n');
        if (p.expiryTs > 0) {
            b.append("انقضا: ").append(Fa.date(p.expiryTs)).append(" — ")
                    .append(Fa.remaining(p.expiryTs));
        } else {
            b.append("انقضا: بدون انقضا");
        }
        if (p.createdBy.length() > 0) b.append("\nساخته‌شده توسط: ").append(p.createdBy);
        return b.toString();
    }

    private void openDetail(final Profile p) {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_detail, null);
        TextView tvName = v.findViewById(R.id.tvDName);
        TextView tvStatus = v.findViewById(R.id.tvDStatus);
        TextView tvInfo = v.findViewById(R.id.tvDInfo);
        TextView tvUuid = v.findViewById(R.id.tvDUuid);
        LinearLayout rows = v.findViewById(R.id.linkRows);
        Button btnToggle = v.findViewById(R.id.btnDToggle);
        TextView tvCustom = v.findViewById(R.id.tvDCustom);

        tvName.setText(p.name);
        fillStatus(tvStatus, p);
        tvInfo.setText(infoText(p));
        tvUuid.setText(p.uuid);
        tvUuid.setOnClickListener(x -> copy(p.uuid));
        btnToggle.setText(p.enabled ? "قطع دسترسی" : "وصل کردن");

        int protos = prefs.protocols();
        addLinkRow(rows, "VLESS", p.vlessLink(host()), (protos & 1) != 0);
        addLinkRow(rows, "VMESS", p.vmessLink(host()), (protos & 2) != 0);
        addLinkRow(rows, "TROJAN", p.trojanLink(host()), (protos & 4) != 0);
        addLinkRow(rows, "سابسکریپشن", p.subLink(host()), true);

        if (isOwner) {
            LinearLayout customRow = v.findViewById(R.id.customRow);
            customRow.setVisibility(View.VISIBLE);
            tvCustom.setText(p.custom.length() > 0 ? p.custom : "کانفیگ سفارشی (Outline/OpenVPN و…) ثبت نشده");
            v.findViewById(R.id.btnDCustom).setOnClickListener(x -> editCustom(p));
        } else {
            v.findViewById(R.id.customRow).setVisibility(View.GONE);
        }

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("جزئیات پروفایل")
                .setView(v)
                .setNeutralButton("بستن", null)
                .create();

        // quick actions
        v.findViewById(R.id.btnQ7).setOnClickListener(x -> extend(p, 7, 0, dlg));
        v.findViewById(R.id.btnQ30).setOnClickListener(x -> extend(p, 30, 0, dlg));
        v.findViewById(R.id.btnQ10G).setOnClickListener(x -> extend(p, 0, 10, dlg));
        v.findViewById(R.id.btnDReset).setOnClickListener(x -> {
            busy(true);
            api.opUser(p.uuid, "reset", null, (res, err) -> {
                busy(false);
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                toast("مصرف صفر شد");
                dlg.dismiss();
                loadUsers();
            });
        });
        v.findViewById(R.id.btnDEdit).setOnClickListener(x -> {
            dlg.dismiss();
            openForm(p);
        });
        v.findViewById(R.id.btnDDelete).setOnClickListener(x ->
                confirm("پروفایل «" + p.name + "» حذف شود؟ برگشت‌پذیر نیست.", (Runnable) () -> {
                    busy(true);
                    api.deleteUser(p.uuid, (res, err) -> {
                        busy(false);
                        if (err != null) {
                            toast("خطا: " + err);
                            return;
                        }
                        toast("حذف شد");
                        dlg.dismiss();
                        loadUsers();
                    });
                }));
        btnToggle.setOnClickListener(x -> {
            busy(true);
            api.opUser(p.uuid, "toggle", null, (res, err) -> {
                busy(false);
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                toast(p.enabled ? "دسترسی قطع شد" : "دسترسی وصل شد");
                dlg.dismiss();
                loadUsers();
            });
        });

        dlg.show();
    }

    private void extend(Profile p, long days, double gb, AlertDialog dlg) {
        long newDays = 0;
        double newQuota = 0;
        if (days > 0) {
            long remain = Math.max(p.expiryTs - System.currentTimeMillis(), 0);
            newDays = days + (long) Math.ceil(remain / 86400000.0);
        }
        if (gb > 0) {
            newQuota = p.quotaBytes / 1e9 + gb;
        }
        busy(true);
        api.editUser(p.uuid, null, gb > 0 ? newQuota : null, days > 0 ? newDays : null,
                (res, err) -> {
                    busy(false);
                    if (err != null) {
                        toast("خطا: " + err);
                        return;
                    }
                    toast("اعمال شد");
                    dlg.dismiss();
                    loadUsers();
                });
    }

    private void editCustom(Profile p) {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_custom, null);
        final EditText et = v.findViewById(R.id.etCustom);
        et.setText(p.custom);
        new AlertDialog.Builder(this)
                .setTitle("کانفیگ سفارشی (Outline / OpenVPN / WireGuard …)")
                .setMessage("لینک یا متن کانفیگ را بچسبان؛ هر خط یک کانفیگ است و به سابسکریپشن همین پروفایل اضافه می‌شود.")
                .setView(v)
                .setPositiveButton("ذخیره", (d, w) -> {
                    String custom = et.getText().toString().trim();
                    busy(true);
                    api.opUser(p.uuid, "custom", custom, (res, err) -> {
                        busy(false);
                        if (err != null) {
                            toast("خطا: " + err);
                            return;
                        }
                        toast("ذخیره شد");
                        loadUsers();
                    });
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    private void fillStatus(TextView chip, Profile p) {
        int si = statusIndex(p);
        chip.setText(STATUS_LABELS[si]);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(20));
        bg.setColor((STATUS_COLORS[si] & 0x00FFFFFF) | 0x33000000);
        chip.setBackground(bg);
        chip.setTextColor(STATUS_COLORS[si]);
    }

    private void addLinkRow(LinearLayout rows, String label, String link, boolean show) {
        if (!show) return;
        View row = LayoutInflater.from(this).inflate(R.layout.item_link, rows, false);
        TextView tv = row.findViewById(R.id.tvLLabel);
        TextView tvLink = row.findViewById(R.id.tvLLink);
        tv.setText(label);
        tvLink.setText(link);
        row.findViewById(R.id.btnLCopy).setOnClickListener(x -> copy(link));
        row.findViewById(R.id.btnLShare).setOnClickListener(x -> share(link));
        row.findViewById(R.id.btnLQr).setOnClickListener(x -> showQr(link, label));
        rows.addView(row);
    }

    /* ---------------- sub-admins (owner) ---------------- */

    private void openAdmins() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_admins, null);
        LinearLayout list = v.findViewById(R.id.adminList);
        EditText etU = v.findViewById(R.id.etAUser);
        EditText etP = v.findViewById(R.id.etAPass);
        EditText etMp = v.findViewById(R.id.etAMaxProfiles);
        EditText etMq = v.findViewById(R.id.etAMaxQuota);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("نماینده‌ها (زیرادمین)")
                .setView(v)
                .setNeutralButton("بستن", null)
                .create();

        Runnable load = () -> {
            busy(true);
            api.getAdmins((res, err) -> {
                busy(false);
                list.removeAllViews();
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                JSONArray arr = res.optJSONArray("admins");
                if (arr == null || arr.length() == 0) {
                    TextView t = new TextView(this);
                    t.setText("هنوز نماینده‌ای نساخته‌ای.");
                    t.setTextColor(Color.parseColor("#8A94A6"));
                    t.setPadding(dp(8), dp(8), dp(8), dp(8));
                    list.addView(t);
                    return;
                }
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    SubAdmin a = SubAdmin.from(o);
                    View row = LayoutInflater.from(this).inflate(R.layout.item_admin, list, false);
                    ((TextView) row.findViewById(R.id.tvAUser)).setText(a.user);
                    ((TextView) row.findViewById(R.id.tvACaps)).setText(
                            "سقف: " + Fa.d(a.maxProfiles) + " پروفایل / "
                                    + Fa.d(a.maxQuotaGb) + " گیگ — "
                                    + (a.enabled ? "فعال" : "غیرفعال"));
                    row.findViewById(R.id.btnAToggle).setOnClickListener(x -> {
                        busy(true);
                        api.adminOp(a.user, "toggle", null, (r2, e2) -> {
                            busy(false);
                            if (e2 != null) toast("خطا: " + e2);
                            else toast("انجام شد");
                        });
                    });
                    row.findViewById(R.id.btnADelete).setOnClickListener(x ->
                            confirm("نماینده «" + a.user + "» حذف شود؟", (Runnable) () -> {
                                busy(true);
                                api.deleteAdmin(a.user, (r2, e2) -> {
                                    busy(false);
                                    if (e2 != null) {
                                        toast("خطا: " + e2);
                                        return;
                                    }
                                    toast("حذف شد");
                                    dlg.dismiss();
                                    openAdmins();
                                });
                            }));
                    list.addView(row);
                }
            });
        };
        load.run();

        v.findViewById(R.id.btnACreate).setOnClickListener(x -> {
            String u = etU.getText().toString().trim();
            String p = etP.getText().toString().trim();
            int mp = 0, mq = 0;
            try {
                mp = Integer.parseInt(etMp.getText().toString().trim());
                mq = Integer.parseInt(etMq.getText().toString().trim());
            } catch (Exception ignored) {
            }
            if (u.length() < 3 || p.length() < 3) {
                toast("نام کاربری و رمز حداقل ۳ کاراکتر");
                return;
            }
            busy(true);
            api.createAdmin(u, p, mp, mq, (res, err) -> {
                busy(false);
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                toast("نماینده ساخته شد — ورود: " + u + " / " + p);
                dlg.dismiss();
                openAdmins();
            });
        });

        dlg.show();
    }

    /* ---------------- settings (owner) ---------------- */

    private void openSettings() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null);
        final EditText etUser = v.findViewById(R.id.etSUser);
        final EditText etPass = v.findViewById(R.id.etSPass);
        final EditText etPin = v.findViewById(R.id.etSPin);
        final CheckBox cbVless = v.findViewById(R.id.cbVless);
        final CheckBox cbVmess = v.findViewById(R.id.cbVmess);
        final CheckBox cbTrojan = v.findViewById(R.id.cbTrojan);
        final CheckBox cbIpFix = v.findViewById(R.id.cbSIpFix);
        final EditText etIp = v.findViewById(R.id.etSIp);
        final TextView tvLog = v.findViewById(R.id.tvSLog);

        api.getSettings((res, err) -> {
            if (err == null && res != null) {
                etUser.setHint(res.optString("adminUser", "shadow"));
            }
        });

        int protos = prefs.protocols();
        cbVless.setChecked((protos & 1) != 0);
        cbVmess.setChecked((protos & 2) != 0);
        cbTrojan.setChecked((protos & 4) != 0);
        cbIpFix.setChecked(prefs.ipFix());
        etIp.setText(prefs.ipFixAddr());
        etIp.setEnabled(cbIpFix.isChecked());
        cbIpFix.setOnCheckedChangeListener((b, on) -> etIp.setEnabled(on));

        // op log preview (owner)
        api.getLog((res, err) -> {
            if (err != null || res == null) return;
            JSONArray arr = res.optJSONArray("log");
            if (arr == null || arr.length() == 0) {
                tvLog.setText("لاگ عملیات خالی است");
                return;
            }
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Math.min(arr.length(), 12); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                b.append(Fa.date(o.optLong("ts", 0))).append(" — ")
                        .append(o.optString("actor", "")).append(" — ")
                        .append(o.optString("action", "")).append(" — ")
                        .append(o.optString("target", "")).append('\n');
            }
            tvLog.setText(b.toString().trim());
        });

        new AlertDialog.Builder(this)
                .setTitle("تنظیمات")
                .setView(v)
                .setPositiveButton("ذخیره", (d, w) -> {
                    int np = (cbVless.isChecked() ? 1 : 0) | (cbVmess.isChecked() ? 2 : 0)
                            | (cbTrojan.isChecked() ? 4 : 0);
                    prefs.protocols(np == 0 ? 7 : np);
                    prefs.ipFix(cbIpFix.isChecked());
                    String ip = etIp.getText().toString().trim();
                    prefs.ipFixAddr(ip.length() > 0 ? ip : "104.16.160.3");

                    String nu = etUser.getText().toString().trim();
                    String npw = etPass.getText().toString().trim();
                    if (nu.length() > 0 || npw.length() > 0) {
                        if (npw.length() > 0 && npw.length() < 4) {
                            toast("رمز جدید حداقل ۴ کاراکتر");
                            return;
                        }
                        busy(true);
                        api.saveSettings(nu.length() > 0 ? nu : null,
                                npw.length() > 0 ? npw : null, (res, err) -> {
                                    busy(false);
                                    if (err != null) {
                                        toast("خطا: " + err);
                                        return;
                                    }
                                    if (nu.length() > 0) {
                                        prefs.user(nu);
                                        etUser.setText(nu);
                                    }
                                    toast("رمز پنل تغییر کرد — دفعه بعد با رمز جدید وارد شو");
                                });
                    }

                    String pin = etPin.getText().toString().trim();
                    if (pin.length() > 0) {
                        if (pin.length() != 4) {
                            toast("PIN باید ۴ رقم باشد");
                            return;
                        }
                        prefs.pinHash(Profile.sha256(pin));
                        toast("PIN ثبت شد");
                    }
                })
                .setNeutralButton("حذف PIN", (d, w) -> {
                    prefs.pinHash("");
                    toast("PIN حذف شد");
                })
                .setNegativeButton("بستن", null)
                .show();
    }

    /* ---------------- list adapter ---------------- */

    private class Adapter extends BaseAdapter {

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            Holder h;
            if (v == null) {
                v = LayoutInflater.from(MainActivity.this)
                        .inflate(R.layout.item_profile, parent, false);
                h = new Holder();
                h.name = v.findViewById(R.id.tvName);
                h.status = v.findViewById(R.id.tvStatus);
                h.bar = v.findViewById(R.id.bar);
                h.usage = v.findViewById(R.id.tvUsage);
                h.expiry = v.findViewById(R.id.tvExpiry);
                v.setTag(h);
            } else {
                h = (Holder) v.getTag();
            }
            Profile p = shown.get(position);

            h.name.setText(p.name);
            fillStatus(h.status, p);

            if (p.quotaBytes > 0) {
                h.bar.setVisibility(View.VISIBLE);
                h.bar.setProgressTintList(
                        android.content.res.ColorStateList.valueOf(STATUS_COLORS[statusIndex(p)]));
                long pr = p.usedBytes * 1000 / p.quotaBytes;
                if (pr < 0) pr = 0;
                if (pr > 1000) pr = 1000;
                h.bar.setProgress((int) pr);
            } else {
                h.bar.setVisibility(View.GONE);
            }

            StringBuilder u = new StringBuilder();
            u.append(Fa.bytes(p.usedBytes));
            if (p.quotaBytes > 0) u.append(" / ").append(Fa.bytes(p.quotaBytes));
            h.usage.setText(u.toString());
            if (p.expiryTs > 0) {
                h.expiry.setText(Fa.date(p.expiryTs) + " — " + Fa.remaining(p.expiryTs));
            } else {
                h.expiry.setText("بدون انقضا");
            }
            return v;
        }
    }

    private static class Holder {
        TextView name, status, usage, expiry;
        ProgressBar bar;
    }

}
