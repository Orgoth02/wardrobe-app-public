package com.orgoth02.wardrobe;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Lets the page hand outfit pictures to the home screen widget. */
class WidgetBridge {
    private final Activity activity;

    WidgetBridge(Activity activity) {
        this.activity = activity;
    }

    @JavascriptInterface
    public boolean placed() {
        return OutfitWidget.placed(activity).length > 0;
    }

    @JavascriptInterface
    public void put(int number, String base64) {
        File folder = OutfitWidget.folder(activity);
        if (number < 0 || number > 13 || (!folder.isDirectory() && !folder.mkdirs())) return;
        try (OutputStream out = new FileOutputStream(new File(folder, number + ".jpg"))) {
            out.write(Base64.decode(base64, Base64.DEFAULT));
        } catch (IOException | IllegalArgumentException ignored) {
            // the widget skips a picture it can't read
        }
    }

    @JavascriptInterface
    public void done(int count) {
        activity.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().putInt("count", Math.max(0, count)).apply();
        // don't leave pictures of clothes that are no longer in the closet
        File[] files = OutfitWidget.folder(activity).listFiles();
        if (files != null) {
            for (File f : files) {
                int n;
                try {
                    n = Integer.parseInt(f.getName().replace(".jpg", ""));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (n >= count) f.delete();
            }
        }
        OutfitWidget.refresh(activity);
    }

    /** Asks the home screen to place the widget. False if it can't. */
    @JavascriptInterface
    public boolean add() {
        AppWidgetManager manager = AppWidgetManager.getInstance(activity);
        return manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(new ComponentName(activity, OutfitWidget.class), null, null);
    }
}
