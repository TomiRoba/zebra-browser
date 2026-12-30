package org.zebra;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

/** Рисует ручку прокрутки: тонкую полоску у правого края. Захват и движение остаются в основе. */
public final class Handle {
    private static final int GREY = 0x888888;      // видно и на тёмных, и на светлых страницах
    private static final float EDGE = 3, SLOT = 64;

    private Handle() {}

    /** show: от 0 (спрятана) до 1, hold: от 0 до 1, когда её держат; top: верх места высотой 64 dp. */
    public static void draw(Canvas canvas, Paint paint, RectF rect, int width, float dp, float top, float show, float hold) {
        if (show <= 0) return;
        float wide = mix(4, 7, hold) * dp, tall = mix(40, 52, hold) * dp;
        float right = width - EDGE * dp, middle = top + SLOT * dp / 2;
        rect.set(right - wide, middle - tall / 2, right, middle + tall / 2);
        paint.setColor(GREY | Math.round(mix(0.85f, 1, hold) * show * 255) << 24);
        canvas.drawRoundRect(rect, wide / 2, wide / 2, paint);
    }

    /** Насколько видна ручка, когда страница стоит: на длинной остаётся, на короткой прячется. */
    public static float rest(int page, int screen) {
        return page >= 3L * screen ? 0.7f : 0;
    }

    public static boolean fullscreen(View view) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        WindowInsets insets = view.getRootWindowInsets();
        return insets != null && !insets.isVisible(WindowInsets.Type.statusBars());
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
