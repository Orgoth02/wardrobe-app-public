package com.orgoth02.wardrobe;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Updates the app from the newest GitHub release. Android itself only installs the file over this app
 * if it is signed with the same key, and asks the user before doing it. The closet is kept.
 */
class Updater {
    private static final String LATEST = "https://api.github.com/repos/Orgoth02/wardrobe-app-public/releases/latest";
    private final Activity activity;
    private final WebView web;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean busy;

    Updater(Activity activity, WebView web) {
        this.activity = activity;
        this.web = web;
    }

    /** The build number of the installed app. build.gradle sets versionCode to 100 + build. */
    private long installed() throws Exception {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).getLongVersionCode() - 100;
    }

    @JavascriptInterface
    public void check() {
        worker.execute(() -> {
            try {
                Release r = latest();
                if (r.build > installed()) tell("available", r.size, r.build);
                else tell("current", 0, installed());
            } catch (Exception e) {
                tell("offline", 0, 0);
            }
        });
    }

    @JavascriptInterface
    public void update() {
        if (busy) return;
        busy = true;
        worker.execute(() -> {
            try {
                Release r = latest();
                if (r.build <= installed()) {
                    tell("current", 0, installed());
                    return;
                }
                File apk = new File(new File(activity.getCacheDir(), "update"), "MyWardrobe.apk");
                if (!matches(apk, r)) download(apk, r);
                activity.runOnUiThread(() -> install(apk, r.build));
            } catch (Exception e) {
                tell("failed", 0, 0);
            } finally {
                busy = false;
            }
        });
    }

    private void install(File apk, long build) {
        try {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                // Android makes the user allow this once for each app that installs files.
                tell("allow", 0, build);
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
                return;
            }
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".files", apk);
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            tell("ready", 0, build);
        } catch (ActivityNotFoundException e) {
            tell("failed", 0, build);
        }
    }

    private static final class Release {
        long build, size;
        String address, digest;
    }

    private static HttpURLConnection open(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "MyWardrobe");
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        return c;
    }

    private static Release latest() throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (InputStream in = open(LATEST).getInputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) body.write(buffer, 0, n);
        }
        JSONObject json = new JSONObject(body.toString("UTF-8"));
        Release r = new Release();
        r.build = Long.parseLong(json.getString("tag_name").replace("build-", ""));
        JSONArray files = json.getJSONArray("assets");
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            if (!f.getString("name").equals("MyWardrobe.apk")) continue;
            r.address = f.getString("browser_download_url");
            r.size = f.getLong("size");
            r.digest = f.optString("digest", "");
        }
        if (r.address == null || !r.address.startsWith("https://")) throw new IOException("No app in the release");
        return r;
    }

    /** True if the file is already a complete, undamaged copy of this release. */
    private static boolean matches(File file, Release r) throws Exception {
        if (file.length() != r.size) return false;
        if (!r.digest.startsWith("sha256:")) return false;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) sha.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder("sha256:");
        for (byte b : sha.digest()) hex.append(String.format("%02x", b & 0xff));
        return hex.toString().equals(r.digest);
    }

    private void download(File apk, Release r) throws Exception {
        File folder = apk.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No space");
        tell("downloading", 0, r.build);
        long done = 0;
        int shown = 0;
        try (InputStream in = open(r.address).getInputStream(); OutputStream out = new FileOutputStream(apk)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                done += n;
                int percent = (int) (done * 100 / Math.max(1, r.size));
                if (percent > shown) tell("downloading", shown = percent, r.build);
            }
        }
        if (done != r.size || (r.digest.startsWith("sha256:") && !matches(apk, r))) throw new IOException("Damaged download");
    }

    private void tell(String state, long number, long build) {
        web.post(() -> web.evaluateJavascript("window.onUpdate&&window.onUpdate('" + state + "'," + number + "," + build + ")", null));
    }
}
