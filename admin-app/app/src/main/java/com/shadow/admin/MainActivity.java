package com.shadow.admin;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String DEFAULT_SERVER = "https://cf-vless.massih.workers.dev";

    private static final int[] STATUS_COLORS = {
            Color.parseColor("#22C55E"), // فعال
            Color.parseColor("#8B93A7"), // غیرفعال
            Color.parseColor("#F59E0B"), // منقضی
            Color.parseColor("#EF4444"), // اتمام حجم
    };
    private static final String[] STATUS_LABELS = {"فعال", "غیرفعال", "منقضی", "اتمام حجم"};

    private Prefs prefs;
    private Api api;

    private View loginView, mainView;
    private EditText etServer, etUser, etPass, etIpFix;
    private CheckBox cbIpFix;
    private TextView tvServer, tvCount, tvEmpty, tvMaster;
    private ListView list;
    private ProgressBar progress;

    private final List<Profile> items = new ArrayList<>();
    private Adapter adapter;
    private String masterUuid = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);
        api = new Api(prefs);

        loginView = findViewById(R.id.viewLogin);
        mainView = findViewById(R.id.viewMain);
        etServer = findViewById(R.id.etServer);
        etUser = findViewById(R.id.etUser);
        etPass = findViewById(R.id.etPass);
        etIpFix = findViewById(R.id.etIpFix);
        cbIpFix = findViewById(R.id.cbIpFix);
        tvServer = findViewById(R.id.tvServer);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvMaster = findViewById(R.id.tvMaster);
        list = findViewById(R.id.list);
        progress = findViewById(R.id.progress);

        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> openDetail(items.get(pos)));

        findViewById(R.id.btnLogin).setOnClickListener(v -> doLogin());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> loadUsers());
        findViewById(R.id.btnAdd).setOnClickListener(v -> openForm(null));
        findViewById(R.id.btnLogout).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setMessage("از پنل خارج می‌شوی؟")
                        .setPositiveButton("خروج", (d, w) -> {
                            prefs.logout();
                            showLogin();
                        })
                        .setNegativeButton("انصراف", null)
                        .show());
        findViewById(R.id.btnMasterCopy).setOnClickListener(v -> copy(masterLink()));
        findViewById(R.id.btnMasterShare).setOnClickListener(v -> share(masterLink()));

        cbIpFix.setOnCheckedChangeListener((b, on) ->
                etIpFix.setVisibility(on ? View.VISIBLE : View.GONE));

        if (prefs.token().length() > 0 && prefs.pass().length() > 0) {
            showMain();
            loadUsers();
        } else {
            showLogin();
        }
    }

    /* ---------------- screens ---------------- */

    private void showLogin() {
        loginView.setVisibility(View.VISIBLE);
        mainView.setVisibility(View.GONE);
        String s = prefs.server();
        etServer.setText(s.length() > 0 ? s : DEFAULT_SERVER);
        etUser.setText(prefs.user());
        etPass.setText("");
        cbIpFix.setChecked(prefs.ipFix());
        etIpFix.setText(prefs.ipFixAddr());
        etIpFix.setVisibility(prefs.ipFix() ? View.VISIBLE : View.GONE);
    }

    private void showMain() {
        loginView.setVisibility(View.GONE);
        mainView.setVisibility(View.VISIBLE);
        tvServer.setText(host());
        tvMaster.setText(masterLink());
    }

    private void busy(boolean on) {
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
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
        String ip = "";
        if (cbIpFix.isChecked()) {
            ip = etIpFix.getText().toString().trim();
            if (ip.length() == 0) ip = "104.16.160.3";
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
        prefs.ipFix(cbIpFix.isChecked());
        prefs.ipFixAddr(ip);
        busy(true);
        api.login(u, p, (res, err) -> {
            busy(false);
            if (err != null) {
                toast("ورود ناموفق: " + err);
                return;
            }
            showMain();
            loadUsers();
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
            masterUuid = res.optString("master", "");
            items.clear();
            JSONArray arr = res.optJSONArray("users");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) items.add(Profile.from(o));
                }
            }
            adapter.notifyDataSetChanged();
            tvCount.setText(Fa.d(items.size()) + " پروفایل");
            tvMaster.setText(masterLink());
            tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            list.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private String masterLink() {
        return masterUuid.length() > 0 ? subLink(masterUuid) : "";
    }

    /* ---------------- links ---------------- */

    private String subLink(String uuid) {
        return "https://" + host() + "/sub/" + uuid;
    }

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

    private String vlessLink(String uuid, String name) {
        String h = host();
        return "vless://" + uuid + "@" + h + ":443?encryption=none&security=tls&sni=" + h
                + "&fp=chrome&type=ws&host=" + h + "&path=%2F%3Fed%3D2560#" + encComp(name);
    }

    /* ---------------- clipboard / share ---------------- */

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
        startActivity(Intent.createChooser(i, "اشتراک‌گذاری لینک"));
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
                    String qs = etQuota.getText().toString().trim();
                    String ds = etDays.getText().toString().trim();
                    double q = 0, days = 0;
                    try {
                        if (qs.length() > 0) q = Double.parseDouble(qs);
                    } catch (Exception ignored) {
                    }
                    try {
                        if (ds.length() > 0) days = Double.parseDouble(ds);
                    } catch (Exception ignored) {
                    }
                    if (q < 0 || days < 0) {
                        toast("مقدار نامعتبر است");
                        return;
                    }
                    final double fq = q;
                    final long fd = (long) days;
                    final String fname = name;
                    if (p == null) {
                        busy(true);
                        api.createUser(fname, fq, fd, (res, err) -> {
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
                        api.editUser(p.uuid, fname, fq, fd, (res, err) -> {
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

    /* ---------------- detail dialog ---------------- */

    private void fillStatus(TextView chip, Profile p) {
        int si = statusIndex(p);
        chip.setText(STATUS_LABELS[si]);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(20));
        bg.setColor((STATUS_COLORS[si] & 0x00FFFFFF) | 0x33000000);
        chip.setBackground(bg);
        chip.setTextColor(STATUS_COLORS[si]);
    }

    private float dp(int v) {
        return v * getResources().getDisplayMetrics().density;
    }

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
            long pc = p.quotaBytes > 0 ? Math.round(p.usedBytes * 100.0 / p.quotaBytes) : 0;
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
        return b.toString();
    }

    private void openDetail(final Profile p) {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_detail, null);
        TextView tvName = v.findViewById(R.id.tvDName);
        TextView tvStatus = v.findViewById(R.id.tvDStatus);
        TextView tvInfo = v.findViewById(R.id.tvDInfo);
        TextView tvUuid = v.findViewById(R.id.tvDUuid);
        TextView tvVless = v.findViewById(R.id.tvDVless);
        TextView tvSub = v.findViewById(R.id.tvDSub);
        Button btnToggle = v.findViewById(R.id.btnDToggle);

        tvName.setText(p.name);
        fillStatus(tvStatus, p);
        tvInfo.setText(infoText(p));
        tvUuid.setText(p.uuid);
        final String vless = vlessLink(p.uuid, p.name);
        final String sub = subLink(p.uuid);
        tvVless.setText(vless);
        tvSub.setText(sub);
        btnToggle.setText(p.enabled ? "قطع دسترسی" : "وصل کردن");

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("جزئیات پروفایل")
                .setView(v)
                .setNeutralButton("بستن", null)
                .create();

        v.findViewById(R.id.btnDVlessCopy).setOnClickListener(x -> copy(vless));
        v.findViewById(R.id.btnDVlessShare).setOnClickListener(x -> share(vless));
        v.findViewById(R.id.btnDSubCopy).setOnClickListener(x -> copy(sub));
        v.findViewById(R.id.btnDSubShare).setOnClickListener(x -> share(sub));

        btnToggle.setOnClickListener(x -> {
            busy(true);
            api.toggleUser(p.uuid, (res, err) -> {
                busy(false);
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                p.enabled = !p.enabled;
                dlg.dismiss();
                loadUsers();
                toast(p.enabled ? "دسترسی وصل شد" : "دسترسی قطع شد");
            });
        });

        v.findViewById(R.id.btnDReset).setOnClickListener(x -> {
            busy(true);
            api.resetUser(p.uuid, (res, err) -> {
                busy(false);
                if (err != null) {
                    toast("خطا: " + err);
                    return;
                }
                p.usedBytes = 0;
                dlg.dismiss();
                loadUsers();
                toast("مصرف صفر شد");
            });
        });

        v.findViewById(R.id.btnDEdit).setOnClickListener(x -> {
            dlg.dismiss();
            openForm(p);
        });

        v.findViewById(R.id.btnDDelete).setOnClickListener(x ->
                new AlertDialog.Builder(this)
                        .setMessage("پروفایل «" + p.name + "» حذف شود؟ این کار برگشت‌پذیر نیست.")
                        .setPositiveButton("حذف", (d, w) -> {
                            busy(true);
                            api.deleteUser(p.uuid, (res, err) -> {
                                busy(false);
                                if (err != null) {
                                    toast("خطا: " + err);
                                    return;
                                }
                                dlg.dismiss();
                                loadUsers();
                                toast("حذف شد");
                            });
                        })
                        .setNegativeButton("انصراف", null)
                        .show());

        dlg.show();
    }

    /* ---------------- list adapter ---------------- */

    private class Adapter extends BaseAdapter {

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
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
            Profile p = items.get(position);

            h.name.setText(p.name);
            fillStatus(h.status, p);

            if (p.quotaBytes > 0) {
                h.bar.setVisibility(View.VISIBLE);
                h.bar.setProgressTintList(ColorStateList.valueOf(STATUS_COLORS[statusIndex(p)]));
                long pr = p.usedBytes * 1000 / p.quotaBytes;
                if (pr < 0) pr = 0;
                if (pr > 1000) pr = 1000;
                h.bar.setProgress((int) pr);
            } else {
                h.bar.setVisibility(View.GONE);
            }

            h.usage.setText(infoText(p).replace("\n", "  "));
            if (p.expiryTs > 0) {
                h.expiry.setText("انقضا: " + Fa.date(p.expiryTs) + " — " + Fa.remaining(p.expiryTs));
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
