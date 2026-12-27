package com.cybereun.softschedule;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/** 앱에 담긴 화면(assets/web)을 띄우고 앱의 기능을 잇는다. 창 없이 동기화만 할 때도 같은 화면을 쓴다. */
final class Page extends WebViewClient {
    private static final String HOST = "appassets.androidplatform.net";
    private final Context app;

    private Page(Context app) { this.app = app; }

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    static void open(Context app, WebView web, Host host) {
        host.web = web;
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(host, "SoftHost");
        web.setWebViewClient(new Page(app));
        web.loadUrl("https://" + HOST + "/index.html");
    }

    /** 앱에 담긴 파일과 구글 드라이브만 열고 다른 주소는 열지 않는다. */
    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }

    @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl();
        if ("data".equals(u.getScheme()) || "blob".equals(u.getScheme())) return null;
        String path = u.getPath();
        if (HOST.equals(u.getHost()) && path != null) {
            String type = path.endsWith(".html") ? "text/html" : path.endsWith(".woff2") ? "font/woff2" : path.endsWith(".png") ? "image/png" : "application/octet-stream";
            try { return new WebResourceResponse(type, "text/html".equals(type) ? "utf-8" : null, app.getAssets().open("web" + path)); } catch (IOException ignored) { }
        } else if (!Cloud.BASE.isEmpty() && u.toString().startsWith(Cloud.BASE + "/")) return null;
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
    }

    /** 화면이 부르는 기능 가운데 창이 없어도 되는 것 */
    static class Host {
        private static final Handler MAIN = new Handler(Looper.getMainLooper());
        final Context app;
        WebView web;

        Host(Context app) { this.app = app; }

        /** web.post는 창에 붙지 않은 동안 실행되지 않으므로 쓰지 않는다. */
        final void call(String js) { MAIN.post(() -> web.evaluateJavascript(js, null)); }

        @JavascriptInterface public boolean headless() { return true; }
        @JavascriptInterface public String insets() { return "0,0"; }
        @JavascriptInterface public String openDate() { return ""; }
        @JavascriptInterface public void alarms(String list) { Alarms.set(app, list); }
        @JavascriptInterface public boolean canNotify() { return Alarms.allowed(app); }
        @JavascriptInterface public boolean canBackup() { return Backup.available(); }
        @JavascriptInterface public boolean backup(String name, String text) { return Backup.save(app, name, text); }

        @JavascriptInterface public String cloudBase() { return Cloud.BASE; }
        @JavascriptInterface public void cloud(int id, String what, boolean fresh) {
            Cloud.ask(app, what, fresh, (token, error) -> cloudAnswer(id, token, error));
        }
        final void cloudAnswer(int id, String token, String error) {
            call("window.softCloud && softCloud(" + id + "," + (error == null ? "{token:" + org.json.JSONObject.quote(token) + "}" : "{error:'" + error + "'}") + ")");
        }
        /** 못 올린 변경이 있는지. 있으면 인터넷이 될 때 앱을 닫아 두어도 올린다. */
        @JavascriptInterface public void dirty(boolean on) { SyncJob.dirty(app, on); }
        /** 한 시간마다 다른 기기의 변경을 받아 알림까지 맞춘다. */
        @JavascriptInterface public void syncJob(boolean on) { SyncJob.hourly(app, on); }
        @JavascriptInterface public void done() { SyncJob.done(); }
    }
}
