package org.zebra;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

/** Вид строки поиска на главном экране. Его же рисует предпросмотр в настройках. */
final class Bar {
    static final int AUTO = 0;                          // цвет значков подбирается по фону
    static final String NONE = "", VOICE = "voice", PHOTO = "photo", INCOGNITO = "incognito", TAB = "tab";
    static final int[] SLOTS = {R.id.b0, R.id.b1, R.id.b2, R.id.b3};
    private static final int BUTTON = 46;

    int color, opacity, ink, round, height, side, stroke, icons, logo;
    boolean stripes;
    static Runnable changed;                            // открытые настройки перерисовывают образец
    String hint;
    final String[] buttons = new String[SLOTS.length];

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("zebra_bar", Context.MODE_PRIVATE);
    }

    static Bar load(Context c) {
        SharedPreferences p = prefs(c);
        Bar b = new Bar();
        b.color = p.getInt("color", 0xFF5A5560);
        b.opacity = p.getInt("opacity", 75);
        b.ink = p.getInt("ink", AUTO);
        b.round = p.getInt("round", 100);
        b.height = p.getInt("height", 52);
        b.side = p.getInt("side", 0);
        b.stroke = p.getInt("stroke", 0);
        b.icons = p.getInt("icons", 24);
        b.logo = p.getInt("logo", 0);
        b.stripes = p.getBoolean("stripes", false);
        b.hint = p.getString("hint", c.getString(R.string.bar_hint));
        for (int i = 0; i < SLOTS.length; i++) {
            b.buttons[i] = p.getString("button" + i, i == 0 ? VOICE : i == 1 ? PHOTO : NONE);
        }
        return b;
    }

    void save(Context c) {
        SharedPreferences.Editor e = prefs(c).edit().putInt("color", color).putInt("opacity", opacity).putInt("ink", ink)
                .putInt("round", round).putInt("height", height).putInt("side", side).putInt("stroke", stroke)
                .putInt("icons", icons).putInt("logo", logo).putBoolean("stripes", stripes).putString("hint", hint);
        for (int i = 0; i < SLOTS.length; i++) e.putString("button" + i, buttons[i]);
        e.apply();
    }

    static void reset(Context c) {
        prefs(c).edit().clear().apply();
    }

    static int[] placed(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, BarWidget.class));
    }

    static void updateAll(Context c) {
        for (int id : placed(c)) update(c, id);
    }

    static void update(Context c, int id) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        Bundle size = manager.getAppWidgetOptions(id);
        int width = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        manager.updateAppWidget(id, load(c).views(c, width > 0 ? width : 320, height > 0 ? height : 64));
    }

    int inkColor() {
        if (ink != AUTO) return ink;
        return opacity >= 50 && Color.luminance(color) > 0.4f ? 0xFF000000 : 0xFFFFFFFF;
    }

    RemoteViews views(Context c, int widthDp, int heightDp) {
        float dp = c.getResources().getDisplayMetrics().density;
        int tall = Math.min(height, heightDp), wide = Math.max(widthDp - 2 * side, 60);
        int gap = Math.round((heightDp - tall) * dp / 2), edge = Math.round(side * dp), tint = inkColor();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.bar);
        v.setViewPadding(R.id.bar, edge, gap, edge, gap);
        v.setImageViewBitmap(R.id.back, background(Math.round(wide * dp), Math.round(tall * dp), dp, tint));

        v.setTextViewText(R.id.hint, hint);
        v.setTextColor(R.id.hint, tint);
        v.setTextViewTextSize(R.id.hint, TypedValue.COMPLEX_UNIT_DIP, icons * 0.68f);
        v.setContentDescription(R.id.hint, c.getString(R.string.bar_hint));
        v.setOnClickPendingIntent(R.id.hint, tap(c, 0, "search"));

        int pad = Math.round(Math.max(0, BUTTON - icons) * dp / 2);
        v.setViewVisibility(R.id.logo, logo == 2 ? View.GONE : View.VISIBLE);
        v.setImageViewResource(R.id.logo, logo == 1 ? R.drawable.ic_search : R.drawable.ic_zebra);
        v.setInt(R.id.logo, "setColorFilter", tint);
        int logoPad = Math.max(0, pad - Math.round((logo == 0 ? 5 : 0) * dp));      // зебра чуть крупнее
        v.setViewPadding(R.id.logo, logoPad, 0, logoPad, 0);
        v.setOnClickPendingIntent(R.id.logo, tap(c, 1, logo == 1 ? "search" : "open"));

        String[] names = c.getString(R.string.bar_actions).split("\\|");
        for (int i = 0; i < SLOTS.length; i++) {
            int slot = SLOTS[i];
            String action = buttons[i];
            v.setViewVisibility(slot, action.equals(NONE) ? View.GONE : View.VISIBLE);
            if (action.equals(NONE)) continue;
            int icon = icon(action);
            if (icon != 0) {
                v.setImageViewResource(slot, icon);
                v.setInt(slot, "setColorFilter", tint);
                v.setContentDescription(slot, names[number(action)]);
            } else {
                int size = Math.round(icons * dp);
                Bitmap site = SiteIcons.get(c, action, found -> {
                    updateAll(c);
                    if (changed != null) changed.run();
                });
                v.setImageViewBitmap(slot, site == null ? letter(action, size, tint) : rounded(site, size));
                v.setInt(slot, "setColorFilter", site == null ? tint : 0);
                v.setContentDescription(slot, host(action));
            }
            v.setViewPadding(slot, pad, 0, pad, 0);
            v.setOnClickPendingIntent(slot, tap(c, 2 + i, action));
        }
        return v;
    }

    /** Место действия в списке bar_actions. */
    static int number(String action) {
        switch (action) {
            case NONE: return 0;
            case VOICE: return 1;
            case PHOTO: return 2;
            case INCOGNITO: return 3;
            case TAB: return 4;
            default: return 5;
        }
    }

    private static int icon(String action) {
        switch (action) {
            case VOICE: return R.drawable.ic_voice;
            case PHOTO: return R.drawable.ic_photo;
            case INCOGNITO: return R.drawable.ic_incognito;
            case TAB: return R.drawable.ic_tab;
            default: return 0;
        }
    }

    static String host(String url) {
        String host = Uri.parse(url).getHost();
        if (host == null) return url;
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    private static PendingIntent tap(Context c, int code, String action) {
        Intent i = new Intent(c, BarAction.class).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Bitmap background(int w, int h, float dp, int tint) {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(w, 1), Math.max(h, 1), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float line = stroke * dp, r = Math.max(0, h / 2f * round / 100f - line / 2);
        RectF box = new RectF(line / 2, line / 2, w - line / 2, h - line / 2);
        Path shape = new Path();
        shape.addRoundRect(box, r, r, Path.Direction.CW);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor((color & 0xFFFFFF) | Math.round(opacity * 2.55f) << 24);
        canvas.drawPath(shape, p);
        if (stripes) {
            canvas.save();
            canvas.clipPath(shape);
            p.setColor((tint & 0xFFFFFF) | 0x2E000000);
            for (float x = -h; x < w + h; x += 26 * dp) {
                Path wedge = new Path();                // клин: широкий сверху, острый снизу
                wedge.moveTo(x + h * 0.7f, 0);
                wedge.lineTo(x + h * 0.7f + 12 * dp, 0);
                wedge.lineTo(x, h);
                wedge.close();
                canvas.drawPath(wedge, p);
            }
            canvas.restore();
        }
        if (stroke > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(line);
            p.setColor(tint);
            canvas.drawPath(shape, p);
        }
        return bitmap;
    }

    private static Bitmap rounded(Bitmap site, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Path shape = new Path();
        shape.addRoundRect(new RectF(0, 0, size, size), size * 0.24f, size * 0.24f, Path.Direction.CW);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BitmapShader shader = new BitmapShader(
                Bitmap.createScaledBitmap(site, size, size, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        p.setShader(shader);
        new Canvas(bitmap).drawPath(shape, p);
        return bitmap;
    }

    /** Пока логотип сайта не скачан: первая буква адреса в кружке. */
    private static Bitmap letter(String url, int size, int tint) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(tint);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size / 12f);
        canvas.drawCircle(size / 2f, size / 2f, size * 0.44f, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(size * 0.55f);
        canvas.drawText(host(url).substring(0, 1).toUpperCase(), size / 2f, size / 2f - (p.ascent() + p.descent()) / 2, p);
        return bitmap;
    }
}
