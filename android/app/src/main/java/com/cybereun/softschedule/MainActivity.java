package com.cybereun.softschedule;

import android.app.Activity;
import android.content.Intent;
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
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** 투명한 창 위에 앱에 담긴 화면(assets/web)을 띄운다. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final int SAVE = 1, OPEN = 2, NOTIFY = 3;
    private WebView web;
    private volatile String insets = "0,0", date = "";
    private String pending;
    private ValueCallback<Uri[]> chooser;
    private Updater updater;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) readDate(getIntent());
        web = new WebView(this);
        updater = new Updater(this, v -> runOnUiThread(() -> web.evaluateJavascript("window.softUpdate && softUpdate(" + (v == null ? "null" : "'" + v + "'") + ")", null)));
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(new Host(), "SoftHost");
        web.setWebViewClient(new Client());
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
        web.loadUrl("https://" + HOST + "/index.html");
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
        updater.close();
        web.destroy();
        super.onDestroy();
    }

    private final class Host {
        @JavascriptInterface public String version() { return BuildConfig.VERSION_NAME; }
        @JavascriptInterface public void check() { updater.check(); }
        @JavascriptInterface public void install() { updater.install(); }
        @JavascriptInterface public String openDate() { String d = date; date = ""; return d; }
        @JavascriptInterface public void alarms(String list) { Alarms.set(MainActivity.this, list); }
        @JavascriptInterface public boolean canNotify() { return Alarms.allowed(MainActivity.this); }
        @JavascriptInterface public void askNotify() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
                else answerNotify();
            });
        }
        @JavascriptInterface public void notifySettings() {
            runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        }
        @JavascriptInterface public boolean canBackup() { return Backup.available(); }
        @JavascriptInterface public boolean backup(String name, String text) { return Backup.save(MainActivity.this, name, text); }
        @JavascriptInterface public String insets() { return insets; }
        @JavascriptInterface public void close() { runOnUiThread(MainActivity.this::finish); }
        @JavascriptInterface public void save(String name, String text) {
            runOnUiThread(() -> {
                pending = text;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), SAVE);
            });
        }
    }

    /** 앱에 담긴 파일만 보여 주고 다른 주소는 열지 않는다. */
    private final class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            if ("data".equals(u.getScheme()) || "blob".equals(u.getScheme())) return null;
            String path = u.getPath();
            if (HOST.equals(u.getHost()) && path != null) {
                String type = path.endsWith(".html") ? "text/html" : path.endsWith(".woff2") ? "font/woff2" : path.endsWith(".png") ? "image/png" : "application/octet-stream";
                try { return new WebResourceResponse(type, "text/html".equals(type) ? "utf-8" : null, getAssets().open("web" + path)); } catch (IOException ignored) { }
            }
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new java.io.ByteArrayInputStream(new byte[0]));
        }
    }
}
