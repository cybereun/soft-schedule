package com.cybereun.softschedule;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.IntentSender;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.Toast;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** 투명한 창 위에 앱에 담긴 화면(assets/web)을 띄운다. */
public class MainActivity extends Activity {
    private static final int SAVE = 1, OPEN = 2, NOTIFY = 3, LOGIN = 4;
    /** 살아 있는 창 */
    static MainActivity live;
    private WebView web;
    private volatile String insets = "0,0", date = "";
    private String pending;
    private ValueCallback<Uri[]> chooser;
    private Updater updater;
    private final Host host = new Host();
    private int login;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) readDate(getIntent());
        live = this;
        SyncJob.finish();
        web = new WebView(this);
        updater = new Updater(this, v -> runOnUiThread(() -> web.evaluateJavascript("window.softUpdate && softUpdate(" + (v == null ? "null" : "'" + v + "'") + ")", null)));
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN);
                return true;
            }
        });

        FrameLayout root = new FrameLayout(this);
        root.addView(web);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int top, bottom, left, right, keyboard = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = i.top; bottom = i.bottom; left = i.left; right = i.right;
                keyboard = in.getInsets(WindowInsets.Type.ime()).bottom;
            } else {
                top = in.getSystemWindowInsetTop(); bottom = in.getSystemWindowInsetBottom();
                left = in.getSystemWindowInsetLeft(); right = in.getSystemWindowInsetRight();
            }
            // 카드가 시스템 바 밑까지 이어지도록 위아래 여백은 화면(CSS)이 맡고, 키보드만 실제로 밀어 올린다.
            v.setPadding(left, 0, right, keyboard);
            float px = getResources().getDisplayMetrics().density;
            insets = Math.round(top / px) + "," + (keyboard > 0 ? 0 : Math.round(bottom / px));
            web.evaluateJavascript("window.softInsets && softInsets()", null);
            return in;
        });
        setContentView(root);
        Page.open(this, web, host);
    }

    /** 알림을 눌러 열었으면 그 일정의 날짜 */
    private void readDate(Intent i) {
        String d = i.getStringExtra("date");
        date = d != null && d.matches("\\d{4}-\\d{2}-\\d{2}") ? d : "";
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        readDate(i);
        if (!date.isEmpty()) web.evaluateJavascript("window.softGo && softGo('" + date + "')", null);
    }

    /** 창을 띄워 둔 채 다른 앱을 쓰는 동안 SyncJob이 부른다. */
    void sync() { web.evaluateJavascript("window.softSync ? softSync() : SoftHost.done()", null); }

    private void answerNotify() {
        web.evaluateJavascript("window.softNotify && softNotify(" + Alarms.allowed(this) + ")", null);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == NOTIFY) answerNotify();
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.softBack ? softBack() : false", r -> { if (!"true".equals(r)) finish(); });
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (code == OPEN && chooser != null) {
            chooser.onReceiveValue(uri == null ? null : new Uri[]{uri});
            chooser = null;
        } else if (code == LOGIN) {
            if (result != RESULT_OK) host.cloudAnswer(login, null, "cancel");
            else try {
                Cloud.token(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data).getAccessToken(), (t, e) -> host.cloudAnswer(login, t, e));
            } catch (ApiException e) { host.cloudAnswer(login, null, "failed"); }
        } else if (code == SAVE) {
            if (uri != null && pending != null) {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(pending.getBytes(StandardCharsets.UTF_8));
                    Toast.makeText(this, "백업을 저장했어요.", Toast.LENGTH_SHORT).show();
                } catch (IOException | RuntimeException e) {
                    Toast.makeText(this, "백업을 저장하지 못했어요.", Toast.LENGTH_LONG).show();
                }
            }
            pending = null;
        }
    }

    @Override protected void onDestroy() {
        if (live == this) live = null;
        updater.close();
        web.destroy();
        super.onDestroy();
    }

    private final class Host extends Page.Host {
        Host() { super(MainActivity.this); }
        @JavascriptInterface @Override public boolean headless() { return false; }
        @JavascriptInterface @Override public void cloud(int id, String what, boolean fresh) {
            if (!"login".equals(what)) { super.cloud(id, what, fresh); return; }
            runOnUiThread(() -> Cloud.ask(MainActivity.this, what, fresh, (t, e) -> cloudAnswer(id, t, e), (PendingIntent i) -> {
                login = id;
                try { startIntentSenderForResult(i.getIntentSender(), LOGIN, null, 0, 0, 0); }
                catch (IntentSender.SendIntentException e) { cloudAnswer(id, null, "failed"); }
            }));
        }
        @JavascriptInterface public String version() { return BuildConfig.VERSION_NAME; }
        @JavascriptInterface public void check() { updater.check(); }
        @JavascriptInterface public void install() { updater.install(); }
        @JavascriptInterface @Override public String openDate() { String d = date; date = ""; return d; }
        @JavascriptInterface public void askNotify() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
                else answerNotify();
            });
        }
        @JavascriptInterface public void notifySettings() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        }
        @JavascriptInterface @Override public String insets() { return insets; }
        @JavascriptInterface public void close() { runOnUiThread(MainActivity.this::finish); }
        @JavascriptInterface public void save(String name, String text) {
            runOnUiThread(() -> {
                pending = text;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), SAVE);
            });
        }
    }
}
