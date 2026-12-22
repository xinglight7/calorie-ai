package com.dsh.calorieai;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private WebView web;
    private final ExecutorService pool = Executors.newCachedThreadPool();

    private static final String HOST = "calorieai.local";
    private static final String URL_INDEX = "https://" + HOST + "/index.html";

    private ValueCallback<Uri[]> fileCallback;
    private static final int REQ_PICK = 1001;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#0e1210"));
        w.setNavigationBarColor(Color.parseColor("#0e1210"));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0e1210"));
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0e1210"));
        web.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 19) WebView.setWebContentsDebuggingEnabled(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return serve(req.getUrl().toString());
            }
            @Override
            @SuppressWarnings("deprecation")
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return serve(url);
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handleNav(req.getUrl().toString());
            }
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleNav(url);
            }
        });

        // 选图（拍照/相册）给 AI 识别食物
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
                i.addCategory(android.content.Intent.CATEGORY_OPENABLE);

                // 按页面传入的 accept 决定类型：图片选图用 image/*，导入备份用 application/json
                String accept = "";
                try {
                    String[] types = params != null ? params.getAcceptTypes() : null;
                    if (types != null && types.length > 0) accept = types[0] == null ? "" : types[0];
                } catch (Exception ignored) { }
                boolean wantJson = accept.contains("json") || accept.contains(".json");
                boolean wantImage = accept.contains("image") && !wantJson;

                if (wantJson) {
                    i.setType("*/*");
                    // 部分文件管理器不认 application/json，用 */* 再过滤更稳
                    i.putExtra(android.content.Intent.EXTRA_MIME_TYPES,
                            new String[]{"application/json", "text/plain", "application/octet-stream"});
                } else if (wantImage) {
                    i.setType("image/*");
                } else {
                    i.setType("*/*");
                }

                try {
                    startActivityForResult(android.content.Intent.createChooser(i, wantJson ? "选择备份文件" : "选择图片"), REQ_PICK);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        web.addJavascriptInterface(new Bridge(), "Native");

        root.addView(web);
        setContentView(root);
        web.loadUrl(URL_INDEX);
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        if (req == REQ_PICK) {
            Uri[] result = null;
            if (res == Activity.RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{ data.getData() };
            }
            if (fileCallback != null) {
                fileCallback.onReceiveValue(result);
                fileCallback = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    /* ---------------- 原生 HTTP 中转 ----------------
     * 为什么需要它：浏览器的 fetch 受 CORS 限制，很多模型服务（含各类中转站）
     * 不返回 Access-Control-Allow-Origin，页面里根本发不出去。
     * 走原生 HttpURLConnection 就没有这个限制，用户填任意 URL 都能用。
     */
    private class Bridge {

        @JavascriptInterface
        public void httpRequest(final String reqId, final String method, final String url,
                                final String headersJson, final String body, final int timeoutMs) {
            pool.execute(new Runnable() {
                public void run() {
                    HttpURLConnection conn = null;
                    try {
                        URL u = new URL(url);
                        String scheme = u.getProtocol();
                        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                            replyError(reqId, "只支持 http/https");
                            return;
                        }
                        conn = (HttpURLConnection) u.openConnection();
                        conn.setRequestMethod(method);
                        conn.setConnectTimeout(Math.min(timeoutMs, 60000));
                        conn.setReadTimeout(Math.min(Math.max(timeoutMs, 5000), 180000));
                        conn.setInstanceFollowRedirects(true);

                        JSONObject h = new JSONObject(headersJson == null ? "{}" : headersJson);
                        java.util.Iterator<String> it = h.keys();
                        while (it.hasNext()) {
                            String k = it.next();
                            String v = h.optString(k, "");
                            // 不转发这些，避免冲突
                            if ("host".equalsIgnoreCase(k) || "content-length".equalsIgnoreCase(k)) continue;
                            conn.setRequestProperty(k, v);
                        }

                        if (body != null && !body.isEmpty()) {
                            conn.setDoOutput(true);
                            OutputStream os = conn.getOutputStream();
                            os.write(body.getBytes("UTF-8"));
                            os.flush();
                            os.close();
                        }

                        int code = conn.getResponseCode();
                        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                        String text = is == null ? "" : readAll(is);
                        reply(reqId, code, text, null);
                    } catch (Exception e) {
                        replyError(reqId, e.getClass().getSimpleName() + ": " + e.getMessage());
                    } finally {
                        if (conn != null) conn.disconnect();
                    }
                }
            });
        }

        @JavascriptInterface
        public String today() { return localToday(); }

        @JavascriptInterface
        public void toast(String msg) { toastJs(msg); }

        /** 保存任意文本文件到「下载」目录。供 CSV 导出使用。 */
        @JavascriptInterface
        public void saveText(final String fileName, final String content, final String mime) {
            pool.execute(new Runnable() {
                public void run() {
                    try {
                        String name = fileName == null || fileName.isEmpty() ? ("热量AI-" + localToday() + ".txt") : fileName;
                        if (Build.VERSION.SDK_INT >= 29) {
                            android.content.ContentValues cv = new android.content.ContentValues();
                            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime == null ? "text/plain" : mime);
                            cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                                    android.os.Environment.DIRECTORY_DOWNLOADS);
                            Uri uri = getContentResolver().insert(
                                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                            if (uri == null) throw new Exception("无法创建文件");
                            OutputStream os = getContentResolver().openOutputStream(uri);
                            os.write(content.getBytes("UTF-8"));
                            os.flush();
                            os.close();
                            toastJs("已保存到 下载/" + name);
                        } else {
                            java.io.File dir = getExternalFilesDir(null);
                            java.io.File f = new java.io.File(dir, name);
                            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                            fo.write(content.getBytes("UTF-8"));
                            fo.close();
                            toastJs("已保存到 " + f.getAbsolutePath());
                        }
                    } catch (Exception e) {
                        toastJs("保存失败: " + e.getMessage());
                    }
                }
            });
        }

        /** 把备份 JSON 写到「下载」目录（Android 10+ 走 MediaStore，无需存储权限） */
        @JavascriptInterface
        public void saveBackup(final String json) {
            pool.execute(new Runnable() {
                public void run() {
                    try {
                        String name = "热量AI备份-" + localToday() + ".json";
                        if (Build.VERSION.SDK_INT >= 29) {
                            android.content.ContentValues cv = new android.content.ContentValues();
                            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
                            cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                                    android.os.Environment.DIRECTORY_DOWNLOADS);
                            Uri uri = getContentResolver().insert(
                                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                            if (uri == null) throw new Exception("无法创建文件");
                            OutputStream os = getContentResolver().openOutputStream(uri);
                            os.write(json.getBytes("UTF-8"));
                            os.flush();
                            os.close();
                            toastJs("已保存到 下载/" + name);
                        } else {
                            java.io.File dir = getExternalFilesDir(null);
                            java.io.File f = new java.io.File(dir, name);
                            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                            fo.write(json.getBytes("UTF-8"));
                            fo.close();
                            toastJs("已保存到 " + f.getAbsolutePath());
                        }
                    } catch (Exception e) {
                        toastJs("保存失败: " + e.getMessage());
                    }
                }
            });
        }
    }

    private void reply(final String reqId, final int code, final String body, final String err) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (web == null) return;
                JSONObject o = new JSONObject();
                try {
                    o.put("code", code);
                    o.put("body", body == null ? "" : body);
                    if (err != null) o.put("error", err);
                } catch (Exception ignored) { }
                String js = "window.__nativeHttpDone(" + jsStr(reqId) + "," + o.toString() + ")";
                web.evaluateJavascript(js, null);
            }
        });
    }

    private void replyError(String reqId, String msg) { reply(reqId, 0, "", msg); }

    private void toastJs(final String msg) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (web != null) {
                    web.evaluateJavascript("window.__nativeToast && window.__nativeToast(" + jsStr(msg) + ")", null);
                }
            }
        });
    }

    private String localToday() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return String.format(java.util.Locale.US, "%04d-%02d-%02d",
                c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1,
                c.get(java.util.Calendar.DAY_OF_MONTH));
    }

    private String jsStr(String v) {
        if (v == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : v.toCharArray()) {
            switch (ch) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append("\"").toString();
    }

    private String readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    /* ---------------- 资源与导航 ---------------- */

    private boolean handleNav(String url) {
        if (url != null && url.startsWith("https://" + HOST)) return false;
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
        return true;
    }

    private WebResourceResponse serve(String url) {
        if (url == null || !url.startsWith("https://" + HOST + "/")) return null;
        String path = url.substring(("https://" + HOST + "/").length());
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        if (path.isEmpty()) path = "index.html";
        if (path.contains("..") || path.startsWith("/")) return notFound();

        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("Cache-Control", "no-store");

            if (path.equals("index.html")) {
                String html = readAll(getAssets().open(path));
                String inject = "<script>window.NATIVE_TODAY=" + jsStr(localToday()) + ";</script>";
                if (html.contains("<head>")) {
                    html = html.replaceFirst("<head>",
                            java.util.regex.Matcher.quoteReplacement("<head>" + inject));
                }
                return new WebResourceResponse("text/html", "utf-8", 200, "OK", headers,
                        new ByteArrayInputStream(html.getBytes("UTF-8")));
            }
            InputStream in = getAssets().open(path);
            return new WebResourceResponse(mimeOf(path), "utf-8", 200, "OK", headers, in);
        } catch (Exception e) {
            return notFound();
        }
    }

    private WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                new HashMap<String, String>(), new ByteArrayInputStream("404".getBytes()));
    }

    private String mimeOf(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
