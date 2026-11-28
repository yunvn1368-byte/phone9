package vn.vicanhan.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import java.io.OutputStream;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.view.View;
import android.view.WindowManager;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class MainActivity extends Activity {
    private static final int PICK_IMAGE = 1;
    private static final int SAVE_FILE = 2;
    private String pendingFile;
    private String pendingMime;
    private Uri lastSaved;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Chặn chụp màn hình, quay màn hình và che nội dung trong danh sách app gần đây
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(Color.parseColor("#F4EFE5"));
        getWindow().setNavigationBarColor(Color.parseColor("#F4EFE5"));
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F4EFE5"));
        applyBars(true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // lưu dữ liệu trong máy (localStorage)
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setAllowContentAccess(true);
        s.setGeolocationEnabled(false);
        s.setSaveFormData(false);
        s.setMediaPlaybackRequiresUserGesture(false);   // cho phép phát âm thanh mở khóa
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient() {
            // Không cho app mở bất kỳ trang web nào khác ngoài giao diện ví
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !request.getUrl().toString().startsWith("file:///android_asset/");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            // Cho phép chọn ảnh từ máy để làm hình nền
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Chọn ảnh nền"), PICK_IMAGE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == PICK_IMAGE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
            return;
        }
        if (requestCode == SAVE_FILE) {
            boolean ok = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && pendingFile != null) {
                try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                    os.write(Base64.decode(pendingFile, Base64.DEFAULT));
                    lastSaved = data.getData();
                    ok = true;
                } catch (Exception e) {
                    ok = false;
                }
            }
            pendingFile = null;
            final boolean done = ok;
            web.evaluateJavascript("window.onFileSaved && window.onFileSaved(" + done + ")", null);
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.evaluateJavascript("window.onAppPause && window.onAppPause()", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.onAndroidBack && window.onAndroidBack()", value -> {
            if (!"true".equals(value)) MainActivity.super.onBackPressed();
        });
    }

    // ----- Màu thanh trạng thái theo giao diện sáng / tối -----
    private void applyBars(boolean light) {
        int c = Color.parseColor(light ? "#F4EFE5" : "#0A0A0C");
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(c);
        if (web != null) web.setBackgroundColor(c);
        View decor = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int v = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(light ? (v | flags) : (v & ~flags));
    }

    // ----- Vân tay -----
    private boolean bioAvailable() {
        if (Build.VERSION.SDK_INT >= 29) {
            BiometricManager bm = getSystemService(BiometricManager.class);
            return bm != null && bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            return getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
        }
        return false;
    }

    @android.annotation.TargetApi(28)
    private void startBio() {
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("Mở Ví yun0213")
                    .setSubtitle("Đặt ngón tay lên cảm biến vân tay")
                    .setNegativeButton("Dùng mật khẩu", getMainExecutor(), (dialog, which) -> sendBio(false))
                    .build();
            prompt.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    sendBio(true);
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    sendBio(false);
                }
            });
        } catch (Exception e) {
            sendBio(false);
        }
    }

    private void sendBio(boolean ok) {
        runOnUiThread(() -> web.evaluateJavascript("window.onBioResult && window.onBioResult(" + ok + ")", null));
    }

    class Bridge {
        // Băm mật khẩu với số vòng tùy chọn (bản mới nhanh hơn)
        @JavascriptInterface
        public String hashPinN(String pin, String salt, int rounds) {
            try {
                PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt.getBytes("UTF-8"), rounds, 256);
                byte[] out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
                StringBuilder sb = new StringBuilder();
                for (byte b : out) sb.append(String.format("%02x", b));
                return sb.toString();
            } catch (Exception e) {
                return "";
            }
        }

        // Băm mật khẩu bằng PBKDF2 (chậm có chủ đích để chống dò mật khẩu)
        @JavascriptInterface
        public String hashPin(String pin, String salt) {
            try {
                PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt.getBytes("UTF-8"), 60000, 256);
                byte[] out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
                StringBuilder sb = new StringBuilder();
                for (byte b : out) sb.append(String.format("%02x", b));
                return sb.toString();
            } catch (Exception e) {
                return "";
            }
        }

        // Lưu file (sao kê Excel) vào nơi người dùng chọn, không cần xin quyền bộ nhớ
        @JavascriptInterface
        public void saveFile(String name, String base64, String mime) {
            pendingFile = base64;
            pendingMime = mime;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                try {
                    startActivityForResult(i, SAVE_FILE);
                } catch (Exception e) {
                    pendingFile = null;
                    web.evaluateJavascript("window.onFileSaved && window.onFileSaved(false)", null);
                }
            });
        }

        @JavascriptInterface
        public void openSaved() {
            runOnUiThread(() -> {
                if (lastSaved == null) return;
                Intent v = new Intent(Intent.ACTION_VIEW);
                v.setDataAndType(lastSaved, pendingMime != null ? pendingMime : "*/*");
                v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(pendingMime != null ? pendingMime : "*/*");
                send.putExtra(Intent.EXTRA_STREAM, lastSaved);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(send, "Gửi file sao kê");
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{v});
                try { startActivity(chooser); } catch (Exception e) { }
            });
        }

        @JavascriptInterface
        public void setSecure(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            });
        }

        @JavascriptInterface
        public void setBars(boolean light) {
            runOnUiThread(() -> applyBars(light));
        }

        @JavascriptInterface
        public boolean bioAvailable() {
            return MainActivity.this.bioAvailable();
        }

        @JavascriptInterface
        public void bioAuth() {
            if (Build.VERSION.SDK_INT < 28) {
                sendBio(false);
                return;
            }
            runOnUiThread(() -> startBio());
        }

        @JavascriptInterface
        public void share(String text, String title) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, title);
            i.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(i, title));
        }

        @JavascriptInterface
        public String version() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void copy(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("yun0213", text));
        }
    }
}
