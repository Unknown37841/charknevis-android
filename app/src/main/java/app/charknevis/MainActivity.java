package app.charknevis;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private WebView web;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        setContentView(web);
        applySystemBars("#f4f6fa", false);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.evaluateJavascript("window.__flushSave && window.__flushSave();", null);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("AndroidBridge");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    private void applySystemBars(String hexColor, boolean dark) {
        Window window = getWindow();
        int bgColor;
        try {
            bgColor = Color.parseColor(hexColor);
        } catch (Exception e) {
            bgColor = Color.parseColor(dark ? "#0f141c" : "#f4f6fa");
        }
        window.setStatusBarColor(bgColor);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.setNavigationBarColor(bgColor);
        }
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
        if (web != null) {
            web.setBackgroundColor(bgColor);
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web != null) {
            web.evaluateJavascript(
                "(function(){return window.__handleAndroidBack ? window.__handleAndroidBack() : false;})()",
                value -> {
                    if (!"true".equals(value)) {
                        MainActivity.super.onBackPressed();
                    }
                }
            );
            return;
        }
        super.onBackPressed();
    }

    private Uri saveBytesToMediaStoreImages(byte[] bytes, String filename) throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null;
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Charknevis");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) return null;

        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) return null;
            out.write(bytes);
        }

        values.clear();
        values.put(MediaStore.Images.Media.IS_PENDING, 0);
        getContentResolver().update(uri, values, null, null);
        return uri;
    }

    private Uri saveBytesToMediaStoreDownloads(byte[] bytes, String filename, String mimeType) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
            values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Charknevis");
            values.put(MediaStore.Downloads.IS_PENDING, 1);

            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return null;

            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return null;
                out.write(bytes);
            }

            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(uri, values, null, null);
            return uri;
        } else {
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) return null;
            File sub = new File(dir, "Charknevis");
            if (!sub.exists()) sub.mkdirs();
            File f = new File(sub, filename);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            }
            return Uri.fromFile(f);
        }
    }

    private void launchShare(Uri uri, String mimeType, String title) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType(mimeType);
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, title));
    }

    private class AndroidBridge {
        @JavascriptInterface
        public void setTheme(final boolean dark) {
            runOnUiThread(() -> applySystemBars(dark ? "#0f141c" : "#f4f6fa", dark));
        }

        @JavascriptInterface
        public void setThemeColors(final String bgHex, final boolean dark) {
            runOnUiThread(() -> applySystemBars(bgHex, dark));
        }

        @JavascriptInterface
        public boolean savePng(String dataUrl, String filename) {
            try {
                int comma = dataUrl.indexOf(',');
                String raw = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
                byte[] bytes = Base64.decode(raw, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    return saveBytesToMediaStoreImages(bytes, filename) != null;
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
                    if (dir == null) return false;
                    File sub = new File(dir, "Charknevis");
                    if (!sub.exists()) sub.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(new File(sub, filename))) {
                        out.write(bytes);
                    }
                    return true;
                }
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean sharePng(String dataUrl, String filename) {
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    return savePng(dataUrl, filename);
                }
                int comma = dataUrl.indexOf(',');
                String raw = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
                byte[] bytes = Base64.decode(raw, Base64.DEFAULT);
                Uri uri = saveBytesToMediaStoreImages(bytes, filename);
                if (uri == null) return false;
                runOnUiThread(() -> launchShare(uri, "image/png", "اشتراک‌گذاری تصویر"));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean saveTextFile(String content, String filename, String mimeType) {
            try {
                byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
                return saveBytesToMediaStoreDownloads(bytes, filename, mimeType) != null;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean shareTextFile(String content, String filename, String mimeType) {
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    return saveTextFile(content, filename, mimeType);
                }
                byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
                Uri uri = saveBytesToMediaStoreDownloads(bytes, filename, mimeType);
                if (uri == null) return false;
                runOnUiThread(() -> launchShare(uri, mimeType, "اشتراک‌گذاری فایل"));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public int getSdkInt() {
            return Build.VERSION.SDK_INT;
        }
    }
}
