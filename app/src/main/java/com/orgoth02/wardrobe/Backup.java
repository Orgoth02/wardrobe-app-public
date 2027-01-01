package com.orgoth02.wardrobe;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Writes the backup file to a place the user picks. The page sends it in pieces. */
class Backup {
    static final int REQUEST = 2;
    private final Activity activity;
    private final WebView web;
    private Uri target;
    private OutputStream out;

    Backup(Activity activity, WebView web) {
        this.activity = activity;
        this.web = web;
    }

    @JavascriptInterface
    public void start(final String name) {
        activity.runOnUiThread(() -> {
            try {
                activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, name), REQUEST);
            } catch (ActivityNotFoundException e) {
                tell("failed");
            }
        });
    }

    void chosen(int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) {
            tell("cancelled");
            return;
        }
        synchronized (this) {
            target = data.getData();
            try {
                out = activity.getContentResolver().openOutputStream(target, "wt");
            } catch (Exception e) {
                out = null;
            }
        }
        tell(out == null ? "failed" : "write");
    }

    @JavascriptInterface
    public synchronized boolean write(String text) {
        if (out == null) return false;
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Closes the file. A backup that did not finish is removed so it can't be mistaken for a good one. */
    @JavascriptInterface
    public synchronized boolean finish(boolean complete) {
        boolean ok = complete && out != null;
        try {
            if (out != null) out.close();
        } catch (IOException e) {
            ok = false;
        }
        out = null;
        if (!ok && target != null) {
            try {
                DocumentsContract.deleteDocument(activity.getContentResolver(), target);
            } catch (Exception ignored) {
                // some storage providers don't allow deleting
            }
        }
        target = null;
        return ok;
    }

    private void tell(String state) {
        web.post(() -> web.evaluateJavascript("window.onBackup&&window.onBackup('" + state + "')", null));
    }
}
