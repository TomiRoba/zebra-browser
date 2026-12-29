package org.zebra;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * Логотип: буква Z с ушками. Буква прочерчивается одной линией, выскакивают ушки, открываются
 * глаза; потом зебра изредка моргает и поводит ушами. Числа те же, что в tools/zebra.py.
 */
public final class Zebra {
    private static final float WIDTH = 18, RIM = 3, EYE = 3.6f;
    private static final long DRAW = 700, EARS = 300, EYES = 620, POP = 260, GROWN = 950;
    private static final long BLINK_EVERY = 7000, BLINK = 260, TWITCH = 520;
    private static final long REPLAY_AFTER = 30 * 60 * 1000, AFTER_SPLASH = 500;

    private static final WeakHashMap<Drawable, Runnable> sRedraws = new WeakHashMap<>();
    private static long sStart = -1;
    private static long sLastDraw;

    private Zebra() {}

    /** Вызывается из класса логотипа вместо его собственного рисования. */
    public static void draw(Canvas canvas, Drawable self, Drawable word,
            float width, float height, float x, float y, float scale, float sway) {
        Rect bounds = self.getBounds();
        if (bounds.isEmpty()) return;
        if (word != null) {
            word.setBounds(bounds);
            word.draw(canvas);
        }
        long now = SystemClock.uptimeMillis();
        if (sStart < 0 && Build.VERSION.SDK_INT >= 31) {
            // Появление уже показала заставка Android (tools/splash.py): дальше только моргаем.
            sStart = now - BLINK_EVERY + AFTER_SPLASH;
        } else if (sStart < 0 || (now - sStart > REPLAY_AFTER && now - sLastDraw > 1000)) {
            sStart = now;
        }
        sLastDraw = now;
        boolean moving = ValueAnimator.areAnimatorsEnabled();
        long time = moving ? now - sStart : GROWN;
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / width, bounds.height() / height);
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        canvas.translate(520.5f, 518.3f);
        canvas.scale(8, 8);
        canvas.translate(-50, -48.5f);
        canvas.rotate(2.8f * sway, 50, 88);
        paint(canvas, time);
        canvas.restore();
        if (moving) next(self, time);
    }

    private static void paint(Canvas canvas, long time) {
        long phase = time >= BLINK_EVERY ? time % BLINK_EVERY : Long.MAX_VALUE;
        float twitch = phase < TWITCH ? (float) Math.sin(2 * Math.PI * phase / TWITCH) * 9 : 0;
        float blink = phase < BLINK ? 1 - 0.9f * (float) Math.sin(Math.PI * phase / BLINK) : 1;

        Path letter = new Path();
        letter.moveTo(29, 37);
        letter.lineTo(71, 37);
        letter.lineTo(29, 79);
        letter.lineTo(71, 79);
        PathMeasure measure = new PathMeasure(letter, false);
        Path drawn = new Path();
        float part = Leaf.out(time / (float) DRAW);
        if (part <= 0) return;
        measure.getSegment(0, measure.getLength() * part, drawn, true);

        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        // Сначала чёрная кайма, чтобы белая зебра была видна и на светлом фоне.
        for (int pass = 0; pass < 2; pass++) {
            float rim = pass == 0 ? RIM : 0;
            int color = pass == 0 ? 0xFF000000 : 0xFFFFFFFF;
            line.setColor(color);
            line.setStrokeWidth(WIDTH + 2 * rim);
            fill.setColor(color);
            canvas.drawPath(drawn, line);
            ear(canvas, fill, 36, -14 + twitch, Leaf.out((time - EARS) / (float) POP), rim);
            ear(canvas, fill, 64, 14 + twitch, Leaf.out((time - EARS - 80) / (float) POP), rim);
        }

        float open = Leaf.out((time - EYES) / (float) POP);
        if (open <= 0) return;
        line.setColor(0xFF000000);
        line.setStrokeWidth(4 * open);
        canvas.drawLine(41.5f, 53.5f, 51, 63, line);
        canvas.drawLine(33.5f, 61.5f, 43, 71, line);
        for (int x = 42; x <= 58; x += 16) {
            canvas.save();
            canvas.scale(open, open * blink, x, 37);
            fill.setColor(0xFF000000);
            canvas.drawCircle(x, 37, EYE, fill);
            fill.setColor(0xFFFFFFFF);
            canvas.drawCircle(x + EYE * 0.32f, 37 - EYE * 0.35f, EYE * 0.32f, fill);
            canvas.restore();
        }
    }

    private static void ear(Canvas canvas, Paint fill, float x, float degrees, float size, float rim) {
        if (size <= 0) return;
        canvas.save();
        canvas.translate(x, 20);
        canvas.rotate(degrees, 0, 11);
        canvas.scale(size, size, 0, 11);
        canvas.drawOval(-5.5f - rim, -11 - rim, 5.5f + rim, 11 + rim, fill);
        canvas.restore();
    }

    /** Просит следующий кадр сам, иначе движение замрёт на полпути. */
    private static void next(Drawable self, long time) {
        long wait = 0;
        if (time >= GROWN) {
            long phase = time % BLINK_EVERY;
            if (time < BLINK_EVERY || phase > TWITCH + 50) wait = BLINK_EVERY - phase;
        }
        Runnable redraw = sRedraws.get(self);
        if (redraw == null) {
            WeakReference<Drawable> ref = new WeakReference<>(self);
            redraw = () -> {
                Drawable d = ref.get();
                if (d != null) d.invalidateSelf();
            };
            sRedraws.put(self, redraw);
        }
        self.unscheduleSelf(redraw);
        self.scheduleSelf(redraw, SystemClock.uptimeMillis() + Math.max(wait, 16));
    }
}
