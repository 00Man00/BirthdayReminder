package com.manleo.niannian;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.net.http.SslError;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int FILE_REQUEST = 11;
    private static final int EXPORT_REQUEST = 12;
    private static final int MAX_EXPORT_BYTES = 4 * 1024 * 1024;

    private final ExecutorService exportExecutor = Executors.newSingleThreadExecutor();
    private WebView webView;
    private ProgressBar progress;
    private LinearLayout errorPanel;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingExportUrl;
    private long lastBackPress;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(getColor(R.color.plum));
        getWindow().setNavigationBarColor(getColor(R.color.paper));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.paper));
        webView = new WebView(this);
        webView.setBackgroundColor(getColor(R.color.paper));
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        progress = new ProgressBar(this);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(42, 42, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        progressParams.topMargin = 24;
        root.addView(progress, progressParams);

        errorPanel = makeErrorPanel();
        root.addView(errorPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        errorPanel.setVisibility(View.GONE);
        setContentView(root);

        configureWebView();
        if (state == null || webView.restoreState(state) == null) {
            webView.loadUrl(BuildConfig.SITE_URL);
        }
    }

    private void configureWebView() {
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(true);
        webView.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webView.getSettings().setSupportMultipleWindows(true);
        webView.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        webView.getSettings().setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isTrustedSite(uri)) return false;
                if (request.isForMainFrame()) openExternal(uri);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap icon) {
                progress.setVisibility(View.VISIBLE);
                errorPanel.setVisibility(View.GONE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                CookieManager.getInstance().flush();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showConnectionError();
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                showConnectionError();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivityForResult(intent, FILE_REQUEST);
                    return true;
                } catch (ActivityNotFoundException exception) {
                    fileCallback = null;
                    callback.onReceiveValue(null);
                    Toast.makeText(MainActivity.this, "没有可用的文件选择器", Toast.LENGTH_SHORT).show();
                    return true;
                }
            }
        });

        webView.setDownloadListener((url, userAgent, disposition, mimeType, size) -> {
            Uri uri = Uri.parse(url);
            if (!isTrustedSite(uri) || !"/api/export".equals(uri.getPath())) {
                openExternal(uri);
                return;
            }
            pendingExportUrl = url;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "niannian-backup-" + System.currentTimeMillis() + ".json");
            try {
                startActivityForResult(intent, EXPORT_REQUEST);
            } catch (ActivityNotFoundException exception) {
                pendingExportUrl = null;
                Toast.makeText(this, "没有可用的文件保存器", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private LinearLayout makeErrorPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(32, 32, 32, 32);
        panel.setBackgroundColor(getColor(R.color.paper));
        TextView message = new TextView(this);
        message.setText(R.string.offline_message);
        message.setTextColor(getColor(R.color.ink));
        message.setTextSize(16);
        message.setGravity(Gravity.CENTER);
        panel.addView(message);
        Button retry = new Button(this);
        retry.setText(R.string.retry);
        retry.setOnClickListener(view -> webView.reload());
        panel.addView(retry);
        return panel;
    }

    private void showConnectionError() {
        progress.setVisibility(View.GONE);
        errorPanel.setVisibility(View.VISIBLE);
    }

    private boolean isTrustedSite(Uri uri) {
        Uri expected = Uri.parse(BuildConfig.SITE_URL);
        return "https".equalsIgnoreCase(uri.getScheme())
                && expected.getHost() != null
                && expected.getHost().equalsIgnoreCase(uri.getHost());
    }

    private void openExternal(Uri uri) {
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"mailto".equalsIgnoreCase(scheme)
                && !"tel".equalsIgnoreCase(scheme)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(this, "无法打开外部链接", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_REQUEST && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
        } else if (requestCode == EXPORT_REQUEST) {
            String url = pendingExportUrl;
            pendingExportUrl = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && url != null) {
                saveExport(url, data.getData());
            }
        }
    }

    private void saveExport(String url, Uri destination) {
        String cookie = CookieManager.getInstance().getCookie(url);
        if (cookie == null || cookie.isEmpty()) {
            Toast.makeText(this, "登录已失效，请重新登录后导出", Toast.LENGTH_LONG).show();
            return;
        }
        exportExecutor.execute(() -> {
            HttpURLConnection connection = null;
            boolean succeeded = false;
            try {
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(15_000);
                if (cookie != null) connection.setRequestProperty("Cookie", cookie);
                connection.setRequestProperty("Accept", "application/json");
                if (connection.getResponseCode() != 200) throw new IllegalStateException("Export request failed");
                String contentType = connection.getContentType();
                if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) {
                    throw new IllegalStateException("Export did not return JSON");
                }
                try (InputStream input = connection.getInputStream();
                     OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
                    if (output == null) throw new IllegalStateException("Cannot open selected file");
                    byte[] buffer = new byte[8192];
                    int total = 0;
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        total += read;
                        if (total > MAX_EXPORT_BYTES) throw new IllegalStateException("Export is too large");
                        output.write(buffer, 0, read);
                    }
                }
                succeeded = true;
            } catch (Exception ignored) {
                // The backup contains personal information. Do not log the URL, cookie or response.
            } finally {
                if (connection != null) connection.disconnect();
                boolean result = succeeded;
                runOnUiThread(() -> Toast.makeText(this,
                        result ? "备份已保存" : "备份保存失败，请重试", Toast.LENGTH_LONG).show());
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        webView.saveState(state);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (errorPanel.getVisibility() == View.VISIBLE) {
            webView.reload();
        } else if (webView.canGoBack()) {
            webView.goBack();
        } else if (System.currentTimeMillis() - lastBackPress < 2000) {
            super.onBackPressed();
        } else {
            lastBackPress = System.currentTimeMillis();
            Toast.makeText(this, "再按一次退出念念", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        exportExecutor.shutdownNow();
        ((ViewGroup) webView.getParent()).removeView(webView);
        webView.destroy();
        super.onDestroy();
    }
}
