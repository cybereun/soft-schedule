package com.cybereun.softschedule;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 새 릴리스를 찾아 내려받아 안드로이드 설치 관리자에 넘긴다.
 * 서명이 이 앱과 다르면 안드로이드가 설치를 거부한다.
 */
final class Updater {
    private static final String REPO = "cybereun/soft-schedule";
    private static final String DONE = BuildConfig.APPLICATION_ID + ".INSTALLED";
    private final Activity app;
    /** 새 버전 번호, ""(최신이거나 설치 화면으로 넘김), null(실패). */
    private final Consumer<String> answer;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { installed(i); }
    };
    private String version = "";

    Updater(Activity app, Consumer<String> answer) {
        this.app = app;
        this.answer = answer;
        IntentFilter filter = new IntentFilter(DONE);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, filter);
    }

    void close() { app.unregisterReceiver(receiver); work.shutdown(); }

    void check() {
        work.execute(() -> {
            try {
                version = newer();
                answer.accept(version);
            } catch (Exception e) { answer.accept(null); }
        });
    }

    void install() {
        work.execute(() -> {
            PackageInstaller installer = app.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(app.getPackageName());
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                id = installer.createSession(p);
                HttpURLConnection c = open(base("download/v" + version) + "/" + apk(version));
                try (PackageInstaller.Session s = installer.openSession(id)) {
                    try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("app", 0, -1)) {
                        copy(in, out);
                        s.fsync(out);
                    } finally { c.disconnect(); }
                    Intent done = new Intent(DONE).setPackage(app.getPackageName());
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(app, id, done, flags).getIntentSender());
                }
            } catch (IOException | RuntimeException e) {
                if (id >= 0) try { installer.abandonSession(id); } catch (RuntimeException ignored) { }
                answer.accept(null);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void installed(Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) app.startActivity(confirm);
        } else if (status != PackageInstaller.STATUS_SUCCESS) answer.accept(null);
    }

    /** 지금보다 새 버전이고 APK도 올라와 있으면 그 번호, 아니면 "". */
    private static String newer() throws Exception {
        HttpURLConnection c = open(BuildConfig.FEED.isEmpty() ? "https://api.github.com/repos/" + REPO + "/releases/latest" : BuildConfig.FEED + "/latest.json");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) { copy(in, body); } finally { c.disconnect(); }
        JSONObject json = new JSONObject(body.toString("UTF-8"));
        String v = json.getString("tag_name").replaceFirst("^v", "");
        if (!v.matches("\\d+\\.\\d+\\.\\d+")) throw new IOException("bad tag");
        JSONArray assets = json.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++)
            if (apk(v).equals(assets.getJSONObject(i).getString("name"))) return compare(v, BuildConfig.VERSION_NAME) > 0 ? v : "";
        throw new IOException("no apk");
    }

    private static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int d = Integer.compare(Integer.parseInt(x[i]), Integer.parseInt(y[i]));
            if (d != 0) return d;
        }
        return 0;
    }

    private static String apk(String v) { return "SoftSchedule-" + v + ".apk"; }
    private static String base(String path) { return BuildConfig.FEED.isEmpty() ? "https://github.com/" + REPO + "/releases/" + path : BuildConfig.FEED; }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }
}
