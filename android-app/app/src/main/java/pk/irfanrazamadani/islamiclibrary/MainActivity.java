package pk.irfanrazamadani.islamiclibrary;

import android.app.Activity;
import android.content.ContentValues;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int FILE_CHOOSER_REQUEST = 4102;
    private static final String APP_URL = "https://irfankhankasturi-boop.github.io/IslamicSpeechesBooks/";
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private OutputStream backupOutput;
    private Uri backupUri;
    private File backupFile;
    private String pendingBackupBase64 = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String path = request.getUrl().getLastPathSegment();
                if ("Jameel Noori Nastaleeq Regular.ttf".equals(path)) {
                    try {
                        return new WebResourceResponse(
                            "font/ttf",
                            null,
                            getAssets().open("fonts/Jameel Noori Nastaleeq Regular.ttf")
                        );
                    } catch (java.io.IOException ignored) { }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("irfankhankasturi-boop.github.io".equals(uri.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (ActivityNotFoundException ignored) { }
                return true;
            }
        });

        webView.addJavascriptInterface(new BackupBridge(), "AndroidBackup");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = params.createIntent();
                // Explicitly request Android's multi-select picker for HTML inputs
                // that carry the multiple attribute.
                if (params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    intent.setType("application/pdf");
                }
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    Toast.makeText(MainActivity.this, "فائل منتخب کرنے کی سہولت دستیاب نہیں", Toast.LENGTH_LONG).show();
                    return false;
                }
                return true;
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                request.setMimeType(mimeType);
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null) request.addRequestHeader("Cookie", cookie);
                request.addRequestHeader("User-Agent", userAgent);
                request.setTitle("اسلامی بیانات و کتب");
                request.setDescription("فائل ڈاؤن لوڈ ہو رہی ہے");
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "IslamicLibrary-" + System.currentTimeMillis() + ".pdf");
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
                Toast.makeText(this, "ڈاؤن لوڈ شروع ہو گیا", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "ڈاؤن لوڈ شروع نہیں ہو سکا", Toast.LENGTH_LONG).show();
            }
        });

        if (savedInstanceState == null) {
            webView.loadUrl(APP_URL);
        } else {
            webView.restoreState(savedInstanceState);
        }
    }


    private class BackupBridge {
        private boolean trusted() {
            return webView != null && webView.getUrl() != null && webView.getUrl().startsWith(APP_URL);
        }
        @JavascriptInterface public synchronized String beginBackup(String name) {
            try {
                if (!trusted()) return "غیر مجاز درخواست";
                abortBackupInternal();
                pendingBackupBase64 = "";
                String safe = name == null ? "Islamic-Library-Backup.zip" : name.replaceAll("[^A-Za-z0-9._-]", "_");
                if (!safe.toLowerCase().endsWith(".zip")) safe += ".zip";
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, safe);
                    values.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    values.put(MediaStore.Downloads.IS_PENDING, 1);
                    backupUri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (backupUri == null) return "Downloads فولڈر میں فائل نہیں بن سکی";
                    backupOutput = getContentResolver().openOutputStream(backupUri, "w");
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    if (!dir.exists() && !dir.mkdirs()) return "Downloads فولڈر دستیاب نہیں";
                    backupFile = new File(dir, safe);
                    backupOutput = new FileOutputStream(backupFile);
                }
                return backupOutput == null ? "فائل کھول نہیں سکی" : "OK";
            } catch (Exception e) { abortBackupInternal(); return e.getMessage(); }
        }
        @JavascriptInterface public synchronized String appendBackupChunk(String chunk) {
            try {
                if (!trusted() || backupOutput == null) return "بیک اَپ فائل کھلی نہیں";
                String combined = pendingBackupBase64 + (chunk == null ? "" : chunk);
                int usable = (combined.length() / 4) * 4;
                if (usable > 0) backupOutput.write(Base64.decode(combined.substring(0, usable), Base64.DEFAULT));
                pendingBackupBase64 = combined.substring(usable);
                return "OK";
            } catch (Exception e) { return e.getMessage(); }
        }
        @JavascriptInterface public synchronized String finishBackup() {
            try {
                if (!trusted() || backupOutput == null) return "بیک اَپ فائل دستیاب نہیں";
                if (!pendingBackupBase64.isEmpty()) backupOutput.write(Base64.decode(pendingBackupBase64, Base64.DEFAULT));
                pendingBackupBase64 = "";
                backupOutput.flush(); backupOutput.close(); backupOutput = null;
                if (Build.VERSION.SDK_INT >= 29 && backupUri != null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(backupUri, values, null, null);
                }
                backupUri = null; backupFile = null;
                return "OK";
            } catch (Exception e) { abortBackupInternal(); return e.getMessage(); }
        }
        @JavascriptInterface public synchronized void abortBackup() { abortBackupInternal(); }
    }
    private synchronized void abortBackupInternal() {
        try { if (backupOutput != null) backupOutput.close(); } catch (Exception ignored) {}
        backupOutput = null;
        try {
            if (Build.VERSION.SDK_INT >= 29 && backupUri != null) getContentResolver().delete(backupUri, null, null);
            else if (backupFile != null) backupFile.delete();
        } catch (Exception ignored) {}
        backupUri = null; backupFile = null; pendingBackupBase64 = "";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST && fileCallback != null) {
            Uri[] result = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            // Some Android document providers return multiple selections in ClipData
            // while parseResult may return only the primary URI. Preserve every URI.
            if (resultCode == RESULT_OK && data != null && data.getClipData() != null) {
                android.content.ClipData clip = data.getClipData();
                java.util.ArrayList<Uri> selected = new java.util.ArrayList<>();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (uri != null && !selected.contains(uri)) selected.add(uri);
                }
                if (data.getData() != null && !selected.contains(data.getData())) {
                    selected.add(data.getData());
                }
                if (!selected.isEmpty()) result = selected.toArray(new Uri[0]);
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        abortBackupInternal();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
