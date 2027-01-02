package com.orgoth02.wardrobe;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Sends things out of the app: a picture to the share sheet, or a shop search to the browser. */
class Share {
    private final Activity activity;

    Share(Activity activity) {
        this.activity = activity;
    }

    /** Opens a shop's search in the browser, or in the shop's own app if it is installed. */
    @JavascriptInterface
    public boolean link(String address) {
        Uri uri = Uri.parse(address);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || !SHOPS.contains(uri.getHost())) return false;
        activity.runOnUiThread(() -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(activity, "No browser to open that with", Toast.LENGTH_SHORT).show();
            }
        });
        return true;
    }

    private static final java.util.List<String> SHOPS = java.util.Arrays.asList(
            "www.depop.com", "www.vinted.com", "www.ebay.com", "poshmark.com", "www.mercari.com", "www.amazon.com");

    @JavascriptInterface
    public boolean image(String base64) {
        try {
            File folder = new File(activity.getCacheDir(), "share");
            if (!folder.isDirectory() && !folder.mkdirs()) return false;
            File file = new File(folder, "outfit.jpg");
            try (OutputStream out = new FileOutputStream(file)) {
                out.write(Base64.decode(base64, Base64.DEFAULT));
            }
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".files", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("image/jpeg")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("", uri));
            activity.runOnUiThread(() -> activity.startActivity(Intent.createChooser(send, "Share outfit")));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
