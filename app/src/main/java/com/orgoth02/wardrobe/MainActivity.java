package com.orgoth02.wardrobe;

import android.app.Activity;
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
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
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
    private OrtSession model;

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

    /** Turns a photo into the numbers that are compared with each clothing type. */
    private JSONArray describe(String base64) throws Exception {
        if (model == null) {
            File file = new File(getFilesDir(), "vision-" + getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode() + ".onnx");
            if (!file.exists()) {
                File part = new File(getFilesDir(), "vision.part");
                try (InputStream in = getAssets().open("vision.onnx"); OutputStream out = new FileOutputStream(part)) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                }
                File[] old = getFilesDir().listFiles((dir, name) -> name.endsWith(".onnx"));
                if (old != null) for (File f : old) f.delete();
                if (!part.renameTo(file)) throw new IllegalStateException("model copy failed");
            }
            model = OrtEnvironment.getEnvironment().createSession(file.getAbsolutePath(), new OrtSession.SessionOptions());
        }
        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
        Bitmap full = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        int side = Math.min(full.getWidth(), full.getHeight());
        Bitmap square = Bitmap.createBitmap(full, (full.getWidth() - side) / 2, (full.getHeight() - side) / 2, side, side);
        Bitmap small = Bitmap.createScaledBitmap(square, SIZE, SIZE, true);
        int[] pixels = new int[SIZE * SIZE];
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
        float[] mean = {0.48145466f, 0.4578275f, 0.40821073f}, std = {0.26862954f, 0.26130258f, 0.27577711f};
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
