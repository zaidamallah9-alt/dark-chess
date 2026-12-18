package com.codex.darkchess;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.IOException;

public class MainActivity extends Activity {
    private static final int MIC_REQUEST = 41;
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    private PermissionRequest pendingMic;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff171716);
        getWindow().setNavigationBarColor(0xff171716);
        web = new WebView(this);
        web.setBackgroundColor(0xff171716);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!HOST.equals(uri.getHost()) || uri.getPath() == null || !uri.getPath().startsWith("/assets/www/")) return null;
                String name = uri.getPath().substring("/assets/www/".length());
                String mime;
                if (name.equals("chess.html")) mime = "text/html";
                else if (name.equals("app-config.js") || name.equals("peerjs.min.js")) mime = "application/javascript";
                else return null;
                try { return new WebResourceResponse(mime, "UTF-8", getAssets().open("www/" + name)); }
                catch (IOException e) { return null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (HOST.equals(uri.getHost())) return false;
                if (request.isForMainFrame() && "https".equals(uri.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) {}
                    return true;
                }
                return false;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    boolean audio = false;
                    for (String r : request.getResources()) if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) audio = true;
                    if (!audio || !HOST.equals(request.getOrigin().getHost())) { request.deny(); return; }
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                        request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    else {
                        pendingMic = request;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST);
                    }
                }});
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest request) { if (pendingMic == request) pendingMic = null; }
        });
        setContentView(web);
        web.loadUrl("https://" + HOST + "/assets/www/chess.html");
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == MIC_REQUEST && pendingMic != null) {
            PermissionRequest request = pendingMic;
            pendingMic = null;
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED)
                request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else request.deny();
        }
    }
    @Override public void onBackPressed() {
        if (web != null) web.evaluateJavascript("(function(){var g=document.getElementById('game');if(g&&!g.classList.contains('hide')){document.getElementById('re').click();return true}return false})()", new ValueCallback<String>() { @Override public void onReceiveValue(String result) { if (!"true".equals(result)) finish(); } });
        else super.onBackPressed();
    }
    @Override protected void onDestroy() { if (web != null) web.destroy(); super.onDestroy(); }
}
