package com.codex.darkchess;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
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
    private final Handler downloadsHandler = new Handler(Looper.getMainLooper());
    private long updateDownloadId = -1;

    private void reportDownload(String state, long loaded, long total) {
        if (web != null) web.evaluateJavascript("window.updateDownloadProgress && window.updateDownloadProgress('" +
            state + "'," + loaded + "," + total + ")", null);
    }
    private final Runnable pollDownload = new Runnable() {
        @Override public void run() {
            if (updateDownloadId < 0) return;
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            try (Cursor c = manager.query(new DownloadManager.Query().setFilterById(updateDownloadId))) {
                if (c == null || !c.moveToFirst()) { reportDownload("failed", 0, 0); return; }
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long loaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (status == DownloadManager.STATUS_SUCCESSFUL) { reportDownload("complete", loaded, total); return; }
                if (status == DownloadManager.STATUS_FAILED) { reportDownload("failed", loaded, total); return; }
                reportDownload("progress", loaded, total);
                downloadsHandler.postDelayed(this, 350);
            } catch (Exception e) { reportDownload("failed", 0, 0); }
        }
    };
    private void downloadUpdate(String tag) {
        if (tag == null || !tag.matches("v[0-9]+\\.[0-9]+\\.[0-9]+")) { reportDownload("failed", 0, 0); return; }
        String url = "https://raw.githubusercontent.com/zaidamallah9-alt/dark-chess/" + tag + "/downloads/Dark-Chess.apk";
        try {
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url))
                .setTitle("Dark Chess " + tag)
                .setDescription("تحميل تحديث شطرنج الظلال")
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "Dark-Chess-" + tag + "-" + System.currentTimeMillis() + ".apk")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            updateDownloadId = manager.enqueue(request);
            downloadsHandler.removeCallbacks(pollDownload);
            downloadsHandler.post(pollDownload);
        } catch (Exception e) { reportDownload("failed", 0, 0); }
    }
    private void openUpdate() {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            Uri file = manager.getUriForDownloadedFile(updateDownloadId);
            if (file == null) { reportDownload("open-failed", 0, 0); return; }
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) { reportDownload("open-failed", 0, 0); }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff171716);
        getWindow().setNavigationBarColor(0xff171716);
        web = new WebView(this);
        web.setBackgroundColor(0xff171716);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            web.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
                @Override public android.view.WindowInsets onApplyWindowInsets(android.view.View view, android.view.WindowInsets insets) {
                    view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                    return insets.consumeSystemWindowInsets();
                }
            });
        }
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
                if (!request.isForMainFrame()) return false;
                return handleNavigation(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNavigation(Uri.parse(url));
            }
            private boolean handleNavigation(Uri uri) {
                if ("darkchess".equals(uri.getScheme())) {
                    if ("download".equals(uri.getHost())) downloadUpdate(uri.getLastPathSegment());
                    else if ("open-update".equals(uri.getHost())) openUpdate();
                    return true;
                }
                if (HOST.equals(uri.getHost())) return false;
                if ("https".equals(uri.getScheme())) {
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
    @Override protected void onDestroy() {
        downloadsHandler.removeCallbacks(pollDownload);
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
