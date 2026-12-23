package com.orgoth02.wardrobe;

import java.util.Map;
import java.util.List;
import java.util.HashMap;
import java.util.ArrayList;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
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
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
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
        help.setText("Press and hold the matching picture to use it as your front or back photo.");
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
        results.setOnLongClickListener(v -> {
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
        results.loadUrl("https://duckduckgo.com/?iax=images&ia=images&q=" + Uri.encode(words));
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

    /** One thing the detector found: what it is, how sure it is, and its box as fractions of the photo. */
    private static final class Found {
        final int kind; final float score, left, top, right, bottom;
        Found(int kind, float score, float[] box) {
            this.kind = kind; this.score = score;
            left = Math.max(0, box[0] - box[2] / 2); top = Math.max(0, box[1] - box[3] / 2);
            right = Math.min(1, box[0] + box[2] / 2); bottom = Math.min(1, box[1] + box[3] / 2);
        }
        float overlap(Found o) {
            float x = Math.max(0, Math.min(right, o.right) - Math.max(left, o.left));
            float y = Math.max(0, Math.min(bottom, o.bottom) - Math.max(top, o.top));
            float both = x * y;
            return both / ((right - left) * (bottom - top) + (o.right - o.left) * (o.bottom - o.top) - both + 1e-9f);
        }
    }

    private static final String[] KINDS = {"bag", "bottom", "dress", "hat", "outer", "shoes", "top"};
    private static final int SHOES = 5;

    /** Finds the clothes in a photo: the surest one of each kind, and up to two shoes. */
    private List<Found> detect(Bitmap photo) throws Exception {
        int in = 640;
        int[] pixels = new int[in * in];
        Bitmap.createScaledBitmap(photo, in, in, true).getPixels(pixels, 0, in, 0, 0, in, in);
        float[] mean = {0.485f, 0.456f, 0.406f}, std = {0.229f, 0.224f, 0.225f};
        FloatBuffer input = FloatBuffer.allocate(3 * in * in);
        for (int c = 0; c < 3; c++)
            for (int p : pixels) input.put((((p >> (16 - 8 * c)) & 255) / 255f - mean[c]) / std[c]);
        input.rewind();
        List<Found> all = new ArrayList<>();
        try (OrtSession detector = load("detect");
             OnnxTensor tensor = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), input, new long[]{1, 3, in, in});
             OrtSession.Result result = detector.run(Collections.singletonMap("pixel_values", tensor))) {
            float[][] logits = ((float[][][]) result.get(0).getValue())[0];
            float[][] boxes = ((float[][][]) result.get(1).getValue())[0];
            for (int q = 0; q < logits.length; q++)
                for (int k = 0; k < KINDS.length; k++) {
                    float score = (float) (1 / (1 + Math.exp(-logits[q][k])));
                    if (score > 0.4f) all.add(new Found(k, score, boxes[q]));
                }
        }
        Collections.sort(all, (a, b) -> Float.compare(b.score, a.score));
        List<Found> kept = new ArrayList<>();
        int[] count = new int[KINDS.length];
        for (Found f : all) {
            if (count[f.kind] >= (f.kind == SHOES ? 2 : 1)) continue;
            boolean same = false;
            for (Found k : kept) if (f.overlap(k) > 0.7f) same = true;
            if (same) continue;
            count[f.kind]++;
            kept.add(f);
        }
        return kept;
    }

    /** Splits a photo of someone wearing an outfit into one see-through PNG per piece. */
    private JSONArray segment(String base64) throws Exception {
        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
        Bitmap photo = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        int w = photo.getWidth(), h = photo.getHeight();
        JSONArray pieces = new JSONArray();
        List<Found> found = detect(photo);
        if (found.isEmpty()) return pieces;

        OrtEnvironment env = OrtEnvironment.getEnvironment();
        float scale = 1024f / Math.max(w, h);
        int sw = Math.round(w * scale), sh = Math.round(h * scale);
        int[] pixels = new int[sw * sh];
        Bitmap.createScaledBitmap(photo, sw, sh, true).getPixels(pixels, 0, sw, 0, 0, sw, sh);
        FloatBuffer image = FloatBuffer.allocate(3 * sw * sh);
        for (int p : pixels) image.put((p >> 16) & 255).put((p >> 8) & 255).put(p & 255);
        image.rewind();
        boolean[][] masks = new boolean[KINDS.length][];
        try (OrtSession encoder = load("mask_encoder");
             OrtSession decoder = load("mask_decoder");
             OnnxTensor tensor = OnnxTensor.createTensor(env, image, new long[]{sh, sw, 3});
             OrtSession.Result encoded = encoder.run(Collections.singletonMap("input_image", tensor))) {
            for (Found f : found) {
                float[] corners = {f.left * sw, f.top * sh, f.right * sw, f.bottom * sh};
                Map<String, OnnxTensor> inputs = new HashMap<>();
                inputs.put("image_embeddings", (OnnxTensor) encoded.get(0));
                inputs.put("point_coords", OnnxTensor.createTensor(env, FloatBuffer.wrap(corners), new long[]{1, 2, 2}));
                inputs.put("point_labels", OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{2, 3}), new long[]{1, 2}));
                inputs.put("mask_input", OnnxTensor.createTensor(env, FloatBuffer.allocate(256 * 256), new long[]{1, 1, 256, 256}));
                inputs.put("has_mask_input", OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{0}), new long[]{1}));
                inputs.put("orig_im_size", OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{h, w}), new long[]{2}));
                try (OrtSession.Result result = decoder.run(inputs)) {
                    FloatBuffer logits = ((OnnxTensor) result.get(0)).getFloatBuffer();
                    if (masks[f.kind] == null) masks[f.kind] = new boolean[w * h];
                    // Only what lies in the detector's box (with a little room) belongs to this piece.
                    int padX = w / 50, padY = h / 50;
                    int x1 = Math.min(w, (int) (f.right * w) + padX), y1 = Math.min(h, (int) (f.bottom * h) + padY);
                    for (int y = Math.max(0, (int) (f.top * h) - padY); y < y1; y++)
                        for (int x = Math.max(0, (int) (f.left * w) - padX); x < x1; x++)
                            if (logits.get(y * w + x) > 0) masks[f.kind][y * w + x] = true;
                } finally {
                    for (Map.Entry<String, OnnxTensor> e : inputs.entrySet())
                        if (!e.getKey().equals("image_embeddings")) e.getValue().close();
                }
            }
        }

        // Head to toe.
        for (int k : new int[]{3, 4, 6, 2, 1, 5, 0}) {
            if (masks[k] == null) continue;
            int x0 = w, y0 = h, x1 = -1, y1 = -1;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if (masks[k][y * w + x]) {
                        x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                        y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                    }
            if (x1 < 0) continue;
            int cw = x1 - x0 + 1, ch = y1 - y0 + 1;
            int[] colors = new int[cw * ch];
            photo.getPixels(colors, 0, cw, x0, y0, cw, ch);
            for (int y = 0; y < ch; y++)
                for (int x = 0; x < cw; x++)
                    if (!masks[k][(y + y0) * w + x + x0]) colors[y * cw + x] = 0;
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            Bitmap.createBitmap(colors, cw, ch, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, png);
            pieces.put(new JSONArray().put(KINDS[k]).put(Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP)));
        }
        return pieces;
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
        public void segment(final int id, final String base64) {
            worker.execute(() -> {
                try {
                    reply(id, MainActivity.this.segment(base64).toString());
                } catch (Throwable e) {
                    reply(id, "[]");
                }
            });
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
