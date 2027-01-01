package com.orgoth02.wardrobe;

import android.view.ViewGroup;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.webkit.GeolocationPermissions;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

public class MainActivity extends Activity {
    private static final int PICK = 1;
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    private static final int LOCATE = 3;
    private GeolocationPermissions.Callback locate;
    private String locateOrigin;
    private Backup backup;
    /** Pictures other apps shared with us, waiting for the page to take them. */
    private final java.util.Queue<String> shared = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private ValueCallback<Uri[]> chooser;
    private Uri shot;
    private static final int SIZE = 224;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final int CUT = 320;
    private OrtSession model, cutter;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Scanner(), "AndroidScan");
        web.addJavascriptInterface(new Updater(this, web), "AndroidUpdate");
        backup = new Backup(this, web);
        web.addJavascriptInterface(backup, "AndroidBackup");
        web.addJavascriptInterface(new Share(this), "AndroidShare");
        web.addJavascriptInterface(new WidgetBridge(this), "AndroidWidget");

        final WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return assets.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                recreate();  // out of memory: restart instead of closing
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !HOST.equals(r.getUrl().getHost());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (!HOST.equals(Uri.parse(origin).getHost())) {  // only the app's own page
                    callback.invoke(origin, false, false);
                } else if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false);
                } else {
                    locate = callback;
                    locateOrigin = origin;
                    requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATE);
                }
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = callback;
                shot = null;
                Intent intent;
                if (params.isCaptureEnabled()) {
                    File file = new File(getCacheDir(), "shot.jpg");
                    shot = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", file);
                    intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                            .putExtra(MediaStore.EXTRA_OUTPUT, shot)
                            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    intent.setClipData(ClipData.newRawUri("", shot));
                } else {
                    intent = params.createIntent();
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                }
                try {
                    startActivityForResult(intent, PICK);
                } catch (ActivityNotFoundException e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        web.loadUrl("https://" + HOST + "/assets/index.html");
        takeIn(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        takeIn(intent);
    }

    /** Reads pictures shared to the app. Only content links from other apps are accepted. */
    @SuppressWarnings("deprecation")
    private void takeIn(Intent intent) {
        if (intent == null || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            uris.add(intent.getParcelableExtra(Intent.EXTRA_STREAM));
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            java.util.ArrayList<Uri> many = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null) uris.addAll(many);
        } else {
            return;
        }
        setIntent(new Intent());  // don't add them again if the screen is rebuilt
        worker.execute(() -> {
            int taken = 0;
            for (Uri uri : uris) {
                // a file: link, or our own provider, could point at this app's private files
                if (taken >= 20 || uri == null || !"content".equals(uri.getScheme())
                        || (getPackageName() + ".files").equals(uri.getAuthority())) continue;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    byte[] bytes = readUpTo(in, 15_000_000);
                    if (bytes == null) continue;
                    shared.add(Base64.encodeToString(bytes, Base64.NO_WRAP));
                    taken++;
                } catch (Exception ignored) {
                    // the other app took the picture back; skip it
                }
            }
            if (taken > 0) web.post(() -> web.evaluateJavascript("window.onShared&&window.onShared()", null));
        });
    }

    /** The whole stream, or null if it is longer than the limit. */
    private static byte[] readUpTo(InputStream in, int limit) throws java.io.IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) {
            if (all.size() + n > limit) return null;
            all.write(buffer, 0, n);
        }
        return all.toByteArray();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != LOCATE || locate == null) return;
        locate.invoke(locateOrigin, results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED, false);
        locate = null;
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Backup.REQUEST) {
            backup.chosen(result, data);
            return;
        }
        if (request != PICK || chooser == null) return;
        Uri[] uris = null;
        if (result == RESULT_OK) {
            if (shot != null) {
                uris = new Uri[]{shot};
            } else if (data != null && data.getClipData() != null) {
                ClipData clip = data.getClipData();
                uris = new Uri[clip.getItemCount()];
                for (int i = 0; i < uris.length; i++) uris[i] = clip.getItemAt(i).getUri();
            } else if (data != null && data.getData() != null) {
                uris = new Uri[]{data.getData()};
            }
        }
        chooser.onReceiveValue(uris);
        chooser = null;
    }

    /**
     * A separate browser for image results. It gets no bridge to the app and no file access.
     * Holding a picture saves a copy to the item.
     */
    private void showStoreSearch(String itemId, String words) {
        if (isFinishing()) return;
        Dialog dialog = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        Button close = new Button(this);
        close.setText("Back to my wardrobe");
        close.setOnClickListener(v -> dialog.dismiss());
        TextView help = new TextView(this);
        help.setText(itemId == null ? "Tap a picture to see where it is from." : "Press and hold the matching picture to use it as your front or back photo.");
        help.setPadding(32, 8, 32, 16);
        WebView results = new WebView(this);
        results.getSettings().setJavaScriptEnabled(true);
        results.getSettings().setDomStorageEnabled(true);
        results.getSettings().setAllowFileAccess(false);
        results.getSettings().setAllowContentAccess(false);
        results.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"https".equals(r.getUrl().getScheme());
            }
        });
        if (itemId != null) results.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = results.getHitTestResult();
            int type = hit.getType();
            if (type != WebView.HitTestResult.IMAGE_TYPE && type != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) return false;
            saveStorePhoto(itemId, hit.getExtra(), dialog);
            return true;
        });
        column.addView(close);
        column.addView(help);
        column.addView(results, new LinearLayout.LayoutParams(-1, 0, 1f));
        dialog.setContentView(column);
        dialog.setOnDismissListener(d -> results.destroy());
        dialog.show();
        results.loadUrl(itemId == null ? shopAddress(words) : "https://duckduckgo.com/?iax=images&ia=images&q=" + Uri.encode(words));
    }

    private static final String SHOP_SEARCH = "https://www.bing.com/images/search?q=";

    /** The search reads spaces as plus signs, and the words have to come first. */
    private static String shopAddress(String words) {
        return SHOP_SEARCH + Uri.encode(words, " ").replace(' ', '+') + "&safeSearch=strict";
    }

    /**
     * Loads an image search out of sight and hands back the photo addresses on it.
     * The hidden page gets no bridge to the app and no file access.
     */
    private void collectPhotos(String words, java.util.function.Consumer<String> done) {
        String script;
        try (InputStream in = getAssets().open("shop.js")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) all.write(buffer, 0, n);
            script = all.toString("UTF-8");
        } catch (Exception e) {
            done.accept("[]");
            return;
        }
        if (isFinishing()) return;
        WebView page = new WebView(this);
        page.getSettings().setJavaScriptEnabled(true);
        page.getSettings().setDomStorageEnabled(true);
        page.getSettings().setAllowFileAccess(false);
        page.getSettings().setAllowContentAccess(false);
        page.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"https".equals(r.getUrl().getScheme());
            }
        });
        addContentView(page, new ViewGroup.LayoutParams(1080, 2400));
        page.setTranslationX(100000);
        page.loadUrl(shopAddress(words));
        final int[] tries = {0};
        page.postDelayed(new Runnable() {
            @Override
            public void run() {
                page.evaluateJavascript(script, found -> {
                    boolean some = found != null && found.startsWith("[");
                    // Six is a full row; after a few seconds take whatever there is.
                    boolean enough = some && found.split("https:").length > 6;
                    if (!enough && ++tries[0] < 16) {
                        page.postDelayed(this, 700);
                        return;
                    }
                    ((ViewGroup) page.getParent()).removeView(page);
                    page.destroy();
                    done.accept(some ? found : "[]");
                });
            }
        }, 1200);
    }

    private void saveStorePhoto(String itemId, String source, Dialog dialog) {
        worker.execute(() -> {
            try {
                byte[] bytes;
                if (source.startsWith("data:image/")) {
                    bytes = Base64.decode(source.substring(source.indexOf(',') + 1), Base64.DEFAULT);
                } else if (source.startsWith("https://")) {
                    HttpURLConnection link = (HttpURLConnection) new URL(source).openConnection();
                    link.setConnectTimeout(10000);
                    link.setReadTimeout(10000);
                    try (InputStream in = link.getInputStream()) {
                        ByteArrayOutputStream all = new ByteArrayOutputStream();
                        byte[] buffer = new byte[1 << 16];
                        for (int n; (n = in.read(buffer)) > 0 && all.size() < 8_000_000; ) all.write(buffer, 0, n);
                        bytes = all.toByteArray();
                    }
                } else {
                    throw new IllegalArgumentException("not a picture link");
                }
                Bitmap picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                float k = Math.min(1f, 900f / Math.max(picture.getWidth(), picture.getHeight()));
                Bitmap sized = Bitmap.createScaledBitmap(picture, Math.round(picture.getWidth() * k), Math.round(picture.getHeight() * k), true);
                ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                sized.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);
                String encoded = Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
                web.post(() -> new AlertDialog.Builder(this)
                        .setTitle("Replace which photo?")
                        .setItems(new String[]{"Front photo", "Back photo"}, (choice, which) -> {
                            web.evaluateJavascript("window.onStorePhoto(" + JSONObject.quote(itemId) + ",'" + encoded + "','"
                                    + (which == 0 ? "front" : "back") + "')", null);
                            dialog.dismiss();
                            Toast.makeText(this, "Photo replaced", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
            } catch (Exception e) {
                web.post(() -> Toast.makeText(this, "Couldn't save that picture. Try another.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    /** Copies a bundled model to storage once per app version and opens it. */
    private OrtSession load(String name) throws Exception {
        long version = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        File file = new File(getFilesDir(), name + "-" + version + ".onnx");
        if (!file.exists()) {
            File part = new File(getFilesDir(), name + ".part");
            try (InputStream in = getAssets().open(name + ".onnx"); OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[1 << 16];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            File[] old = getFilesDir().listFiles((dir, f) -> f.startsWith(name + "-"));
            if (old != null) for (File f : old) f.delete();
            if (!part.renameTo(file)) throw new IllegalStateException("model copy failed");
        }
        return OrtEnvironment.getEnvironment().createSession(file.getAbsolutePath(), new OrtSession.SessionOptions());
    }

    /** Returns the photo as a PNG whose background is transparent. */
    private String removeBackground(String base64) throws Exception {
        if (cutter == null) cutter = load("cutout");
        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
        Bitmap photo = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        int w = photo.getWidth(), h = photo.getHeight(), n = CUT * CUT;
        int[] pixels = new int[n];
        Bitmap.createScaledBitmap(photo, CUT, CUT, true).getPixels(pixels, 0, CUT, 0, 0, CUT, CUT);
        int peak = 1;
        for (int p : pixels) peak = Math.max(peak, Math.max((p >> 16) & 255, Math.max((p >> 8) & 255, p & 255)));
        float[] mean = {0.485f, 0.456f, 0.406f}, std = {0.229f, 0.224f, 0.225f};
        FloatBuffer input = FloatBuffer.allocate(3 * n);
        for (int c = 0; c < 3; c++)
            for (int p : pixels) input.put((((p >> (16 - 8 * c)) & 255) / (float) peak - mean[c]) / std[c]);
        input.rewind();
        int[] mask = new int[n];
        try (OnnxTensor tensor = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), input, new long[]{1, 3, CUT, CUT});
             OrtSession.Result result = cutter.run(Collections.singletonMap(cutter.getInputNames().iterator().next(), tensor))) {
            float[][] out = ((float[][][][]) result.get(0).getValue())[0][0];
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (float[] row : out) for (float v : row) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
            float range = Math.max(hi - lo, 1e-6f);
            for (int y = 0; y < CUT; y++)
                for (int x = 0; x < CUT; x++) {
                    float a = ((out[y][x] - lo) / range - 0.5f) * 2f + 0.5f;  // firmer edges
                    mask[y * CUT + x] = Math.round(255 * Math.max(0f, Math.min(1f, a))) << 24;
                }
        }
        Bitmap small = Bitmap.createBitmap(mask, CUT, CUT, Bitmap.Config.ARGB_8888);
        int[] alpha = new int[w * h], colors = new int[w * h];
        Bitmap.createScaledBitmap(small, w, h, true).getPixels(alpha, 0, w, 0, 0, w, h);
        photo.getPixels(colors, 0, w, 0, 0, w, h);
        for (int i = 0; i < colors.length; i++) colors[i] = (colors[i] & 0x00FFFFFF) | (alpha[i] & 0xFF000000);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        Bitmap.createBitmap(colors, w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, png);
        return Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP);
    }

    /** Turns a photo into the numbers that are compared with each clothing type. */
    private JSONArray describe(String base64) throws Exception {
        if (model == null) model = load("vision");
        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
        Bitmap full = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        int side = Math.min(full.getWidth(), full.getHeight());
        Bitmap square = Bitmap.createBitmap(full, (full.getWidth() - side) / 2, (full.getHeight() - side) / 2, side, side);
        while (square.getWidth() >= SIZE * 2)  // shrink in halves so fine print isn't lost
            square = Bitmap.createScaledBitmap(square, square.getWidth() / 2, square.getWidth() / 2, true);
        Bitmap small = Bitmap.createScaledBitmap(square, SIZE, SIZE, true);
        int[] pixels = new int[SIZE * SIZE];
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
        float[] mean = {0.5f, 0.5f, 0.5f}, std = {0.5f, 0.5f, 0.5f};
        FloatBuffer input = FloatBuffer.allocate(3 * SIZE * SIZE);
        for (int c = 0; c < 3; c++)
            for (int p : pixels) input.put((((p >> (16 - 8 * c)) & 255) / 255f - mean[c]) / std[c]);
        input.rewind();
        try (OnnxTensor tensor = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), input, new long[]{1, 3, SIZE, SIZE});
             OrtSession.Result result = model.run(Collections.singletonMap("pixel_values", tensor))) {
            JSONArray out = new JSONArray();
            for (float v : ((float[][]) result.get(0).getValue())[0]) out.put(v);
            return out;
        }
    }

    /** On-device photo labelling. The photo never leaves the phone. */
    private class Scanner {
        @JavascriptInterface
        public void scan(final int id, final String base64) {
            worker.execute(() -> {
                try {
                    reply(id, describe(base64).toString());
                } catch (Throwable e) {
                    reply(id, "[]");
                }
            });
        }

        @JavascriptInterface
        public void cutout(final int id, final String base64) {
            worker.execute(() -> {
                try {
                    reply(id, new JSONArray().put(removeBackground(base64)).toString());
                } catch (Throwable e) {
                    reply(id, "[]");
                }
            });
        }

        @JavascriptInterface
        public void findOnline(final String itemId, final String words) {
            runOnUiThread(() -> showStoreSearch(itemId, words));
        }

        @JavascriptInterface
        public void shopPhotos(final int id, final String words) {
            runOnUiThread(() -> collectPhotos(words, json -> reply(id, json)));
        }

        @JavascriptInterface
        public String takeShared() {
            String next = shared.poll();
            return next == null ? "" : next;
        }

        /** Downloads one search result picture, so it can be added to the closet. */
        @JavascriptInterface
        public void fetchPicture(final int id, final String address) {
            new Thread(() -> {
                String answer = "[]";
                try {
                    URL url = new URL(address);
                    String host = url.getHost();
                    if ("https".equals(url.getProtocol()) && (host.endsWith(".bing.com") || host.endsWith(".bing.net"))) {
                        HttpURLConnection link = (HttpURLConnection) url.openConnection();
                        link.setConnectTimeout(10000);
                        link.setReadTimeout(10000);
                        try (InputStream in = link.getInputStream()) {
                            byte[] bytes = readUpTo(in, 8_000_000);
                            if (bytes != null) answer = new JSONArray().put(Base64.encodeToString(bytes, Base64.NO_WRAP)).toString();
                        }
                    }
                } catch (Exception ignored) {
                    // answered below with nothing
                }
                reply(id, answer);
            }).start();
        }

        @JavascriptInterface
        public void browse(final String words) {
            runOnUiThread(() -> showStoreSearch(null, words));
        }

        @JavascriptInterface
        public void readTag(final int id, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        .process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener(text -> reply(id, new JSONArray().put(text.getText()).toString()))
                        .addOnFailureListener(e -> reply(id, "[]"));
            } catch (Exception e) {
                reply(id, "[]");
            }
        }

        private void reply(int id, String json) {
            web.post(() -> web.evaluateJavascript("window.onScan(" + id + "," + json + ")", null));
        }
    }
}
