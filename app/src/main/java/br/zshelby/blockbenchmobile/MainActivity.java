package br.zshelby.blockbenchmobile;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final String HOST = "blockbench.local";
    private static final String START_URL = "https://" + HOST + "/index.html";
    private static final String OFFICIAL_WEB = "https://web.blockbench.net/";
    private static final String BUNDLED_VERSION = "5.2.4";

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private File activeRoot; // null = bundled assets

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeRoot = resolveActiveRoot();

        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setSupportZoom(false);
        if (Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        webView.addJavascriptInterface(new Bridge(), "BlockbenchMobile");
        webView.setWebViewClient(new Client());
        webView.setWebChromeClient(new Chrome());
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                try {
                    DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                            Uri.parse(url).getLastPathSegment());
                    ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
                    toast("Download iniciado");
                } catch (Exception e) {
                    toast("Não consegui baixar: " + e.getMessage());
                }
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
        checkForUpdate();
    }

    private File resolveActiveRoot() {
        SharedPreferences prefs = getSharedPreferences("updates", MODE_PRIVATE);
        String version = prefs.getString("active_version", null);
        if (version != null) {
            File dir = new File(getFilesDir(), "updates/" + version);
            if (new File(dir, "index.html").isFile()) return dir;
        }
        return null;
    }

    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (HOST.equals(uri.getHost())) {
                String path = uri.getPath();
                if (path == null || path.equals("/")) path = "/index.html";
                try {
                    InputStream in = openLocal(path.substring(1));
                    if (in != null) {
                        return new WebResourceResponse(mimeFor(path), "UTF-8", in);
                    }
                } catch (Exception ignored) {}
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                        null, new ByteArrayInputStream(new byte[0]));
            }
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            String scheme = uri.getScheme();
            if (HOST.equals(uri.getHost())) return false;
            if ("http".equals(scheme) || "https".equals(scheme)) {
                // Keep plugin/store pages inside only if they are Blockbench domains;
                // everything else goes to the browser.
                String host = uri.getHost() == null ? "" : uri.getHost();
                if (host.endsWith("blockbench.net")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {}
                return true;
            }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (url != null && url.startsWith("https://" + HOST)) {
                view.evaluateJavascript(BLOB_HOOK, null);
            }
        }
    }

    private InputStream openLocal(String rel) throws Exception {
        if (rel.contains("..")) return null;
        if (activeRoot != null) {
            File f = new File(activeRoot, rel);
            if (f.isFile()) return new BufferedInputStream(new FileInputStream(f));
        }
        try {
            return getAssets().open("www/" + rel);
        } catch (Exception e) {
            return null;
        }
    }

    private String mimeFor(String path) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(path);
        if (ext != null) {
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
            if (mime != null) return mime;
        }
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".json") || path.endsWith(".webmanifest")) return "application/json";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".woff")) return "font/woff";
        if (path.endsWith(".ttf")) return "font/ttf";
        return "application/octet-stream";
    }

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                         FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            Intent intent = params.createIntent();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(intent, 42);
            } catch (Exception e) {
                fileCallback = null;
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 42 && fileCallback != null) {
            fileCallback.onReceiveValue(
                    WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
        }
    }

    public class Bridge {
        @JavascriptInterface
        public String getLocalStorageSnapshot() {
            return readStateFile("localstorage.json", "{}");
        }

        @JavascriptInterface
        public void saveLocalStorageSnapshot(String json) {
            writeStateFile("localstorage.json", json);
        }

        @JavascriptInterface
        public String getProjectBackups() {
            return readStateFile("project-backups.json", "[]");
        }

        @JavascriptInterface
        public void saveProjectBackups(String json) {
            writeStateFile("project-backups.json", json);
        }

        @JavascriptInterface
        public String getProjectLibrary() {
            return readStateFile("project-library.json", "[]");
        }

        @JavascriptInterface
        public void saveProjectLibrary(String json) {
            writeStateFile("project-library.json", json);
        }

        @JavascriptInterface
        public void saveBase64(String name, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                String safe = name == null || name.trim().isEmpty() ? "blockbench-file" : name.trim();
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, safe);
                    values.put(MediaStore.Downloads.MIME_TYPE,
                            mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) throw new Exception("MediaStore recusou");
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        out.write(bytes);
                    }
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS);
                    if (!dir.exists()) dir.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(new File(dir, safe))) {
                        out.write(bytes);
                    }
                }
                runOnUiThread(() -> toast("Salvo em Downloads: " + safe));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Erro ao salvar: " + e.getMessage()));
            }
        }
    }

    private static final String BLOB_HOOK =
            "(function(){if(window.__bbMobileHook)return;window.__bbMobileHook=true;" +
            "function handle(a){if(!a||!a.href||(a.href.indexOf('blob:')!==0&&a.href.indexOf('data:')!==0))return false;" +
            "fetch(a.href).then(function(r){return r.blob();}).then(function(b){" +
            "var reader=new FileReader();" +
            "reader.onloadend=function(){var s=reader.result;var i=s.indexOf(',');" +
            "window.BlockbenchMobile.saveBase64(a.download||'blockbench-file',b.type||'',s.substring(i+1));};" +
            "reader.readAsDataURL(b);}).catch(function(err){console.error(err);});return true;}" +
            "var origDispatch=HTMLAnchorElement.prototype.dispatchEvent;" +
            "HTMLAnchorElement.prototype.dispatchEvent=function(e){" +
            "if(e&&e.type==='click'&&this.download&&handle(this))return true;" +
            "return origDispatch.call(this,e);};" +
            "var origClick=HTMLAnchorElement.prototype.click;" +
            "HTMLAnchorElement.prototype.click=function(){" +
            "if(this.download&&handle(this))return;return origClick.call(this);};" +
            "document.addEventListener('click',function(e){" +
            "var a=e.target.closest?e.target.closest('a[download]'):null;" +
            "if(a&&handle(a)){e.preventDefault();e.stopPropagation();}},true);" +
            "var origOpen=window.open;" +
            "window.open=function(url){if(url&&(String(url).indexOf('blob:')===0||String(url).indexOf('data:')===0)){" +
            "handle({href:String(url),download:'blockbench-export'});return null;}" +
            "return origOpen.apply(window,arguments);};})();";

    // Auto-update straight from the official Blockbench web build:
    // no GitHub, no Cloudflare of ours. The official service worker lists
    // every precached file with a revision; when that list changes, the
    // new files are downloaded into app storage and used next launch.
    private void checkForUpdate() {
        new Thread(() -> {
            try {
                String serviceWorker = fetchText(OFFICIAL_WEB + "service_worker.js");
                java.util.TreeSet<String> entries = new java.util.TreeSet<>();
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("\"url\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"revision\"\\s*:\\s*\"([^\"]*)\"")
                        .matcher(serviceWorker);
                while (m.find()) entries.add(m.group(1) + "@" + m.group(2));
                if (entries.isEmpty()) return;
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                for (String e : entries) md.update(e.getBytes(StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                for (byte b : md.digest()) sb.append(String.format("%02x", b));
                String version = "web-" + sb.substring(0, 16);
                String current = getSharedPreferences("updates", MODE_PRIVATE)
                        .getString("active_version", BUNDLED_VERSION);
                if (version.equals(current)) return;

                File dest = new File(getFilesDir(), "updates/" + version);
                if (dest.exists()) deleteRecursive(dest);
                dest.mkdirs();
                String destPath = dest.getCanonicalPath();
                for (String entry : entries) {
                    String path = entry.substring(0, entry.lastIndexOf('@'));
                    if (path.startsWith("./")) path = path.substring(2);
                    if (path.contains("..") || path.startsWith("/")) continue;
                    File out = new File(dest, path);
                    if (!out.getCanonicalPath().startsWith(destPath)) continue;
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    download(OFFICIAL_WEB + path, out);
                }
                File index = new File(dest, "index.html");
                if (!index.isFile() || !new File(dest, "dist/bundle.js").isFile()) {
                    deleteRecursive(dest);
                    return;
                }
                // Keep the mobile persistence layer in the updated build.
                try (InputStream in = getAssets().open("www/mobile-persistence.js");
                     FileOutputStream out = new FileOutputStream(
                             new File(dest, "mobile-persistence.js"))) {
                    out.write(readAll(in));
                }
                String html = new String(java.nio.file.Files.readAllBytes(index.toPath()),
                        StandardCharsets.UTF_8);
                if (!html.contains("mobile-persistence.js")) {
                    html = html.replace("dist/bundle.js",
                            "mobile-persistence.js\"></script>\n\t<script type=\"module\" src=\"dist/bundle.js");
                    java.nio.file.Files.write(index.toPath(),
                            html.getBytes(StandardCharsets.UTF_8));
                }
                getSharedPreferences("updates", MODE_PRIVATE).edit()
                        .putString("active_version", version).apply();
                runOnUiThread(() -> toast(
                        "Blockbench atualizado. Vale na próxima abertura."));
            } catch (Exception ignored) {
                // Offline: bundled/active version keeps working.
            }
        }).start();
    }

    private int compareVersions(String a, String b) {
        String[] pa = a.split("\\."), pb = b.split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private int parseIntSafe(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); }
        catch (Exception e) { return 0; }
    }

    private String fetchText(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        try (InputStream in = conn.getInputStream()) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        }
    }

    private void download(String url, File dest) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(60000);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private String sha256Hex(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private void extractZip(File zip, File dest) throws Exception {
        if (dest.exists()) deleteRecursive(dest);
        dest.mkdirs();
        String destPath = dest.getCanonicalPath();
        try (ZipInputStream zis = new ZipInputStream(
                new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry entry;
            byte[] buf = new byte[65536];
            while ((entry = zis.getNextEntry()) != null) {
                File out = new File(dest, entry.getName());
                if (!out.getCanonicalPath().startsWith(destPath)) continue;
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private void deleteRecursive(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursive(c);
        f.delete();
    }

    private String readStateFile(String name, String fallback) {
        try {
            File f = new File(new File(getFilesDir(), "state"), name);
            if (!f.isFile()) return fallback;
            try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
                return new String(readAll(in), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return fallback;
        }
    }

    private void writeStateFile(String name, String content) {
        if (content == null) return;
        try {
            File dir = new File(getFilesDir(), "state");
            if (!dir.exists()) dir.mkdirs();
            File tmp = new File(dir, name + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            File dest = new File(dir, name);
            if (!tmp.renameTo(dest)) {
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    out.write(content.getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                }
                tmp.delete();
            }
        } catch (Exception ignored) {}
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else moveTaskToBack(true);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) {
            webView.evaluateJavascript(
                    "window.__bbMobileSaveAll && window.__bbMobileSaveAll();", null);
            webView.onPause();
        }
        android.webkit.CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
