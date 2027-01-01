package com.orgoth02.wardrobe;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.RemoteViews;

import java.io.File;
import java.time.LocalDate;

/** Home screen widget: one outfit picture a day, drawn ahead of time by the app. */
public class OutfitWidget extends AppWidgetProvider {
    private static final String NEXT = "com.orgoth02.wardrobe.NEXT_OUTFIT";

    static File folder(Context context) {
        return new File(context.getFilesDir(), "widget");
    }

    static int[] placed(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, OutfitWidget.class));
    }

    static void refresh(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE);
        int count = prefs.getInt("count", 0);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        Bitmap picture = null;
        if (count > 0) {
            long which = (LocalDate.now().toEpochDay() + prefs.getInt("step", 0)) % count;
            BitmapFactory.Options small = new BitmapFactory.Options();
            small.inSampleSize = 2;  // a widget may only carry a small picture
            small.inPreferredConfig = Bitmap.Config.RGB_565;
            picture = BitmapFactory.decodeFile(new File(folder(context), which + ".jpg").getPath(), small);
        }
        views.setViewVisibility(R.id.widget_empty, picture == null ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_next, picture == null || count < 2 ? View.GONE : View.VISIBLE);
        views.setImageViewBitmap(R.id.widget_image, picture);
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.widget_image, open);
        views.setOnClickPendingIntent(R.id.widget_empty, open);
        views.setOnClickPendingIntent(R.id.widget_next, PendingIntent.getBroadcast(context, 1,
                new Intent(context, OutfitWidget.class).setAction(NEXT),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        AppWidgetManager.getInstance(context).updateAppWidget(new ComponentName(context, OutfitWidget.class), views);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (NEXT.equals(intent.getAction())) {
            SharedPreferences prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE);
            prefs.edit().putInt("step", prefs.getInt("step", 0) + 1).apply();
            refresh(context);
        }
    }
}
