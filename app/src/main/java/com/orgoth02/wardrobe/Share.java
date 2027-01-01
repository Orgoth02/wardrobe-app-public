package com.orgoth02.wardrobe;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Opens Android's share sheet for a picture the page drew. The user picks where it goes. */
class Share {
    private final Activity activity;

    Share(Activity activity) {
        this.activity = activity;
    }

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
