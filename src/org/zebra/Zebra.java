package org.zebra;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Matrix;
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
    private static final long BLINK_EVERY = 7000, BLINK = 260, TWITCH = 520, SWAY = 1100;
    private static final long REPLAY_AFTER = 30 * 60 * 1000, AFTER_SPLASH = 500;

    private static final WeakHashMap<Drawable, Runnable> sRedraws = new WeakHashMap<>();
    private static long sStart = -1;
    private static long sLastDraw;

    private Zebra() {}

    /** Вызывается из класса логотипа вместо его собственного рисования. */
    public static void draw(Canvas canvas, Drawable self, Drawable word,
            float width, float height, float x, float y, float scale, float unused) {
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
        Matrix place = new Matrix();
        place.setTranslate(bounds.left, bounds.top);
        place.preScale(bounds.width() / width, bounds.height() / height);
        place.preTranslate(x, y);
        place.preScale(scale, scale);
        place.preTranslate(520.5f, 518.3f);
        place.preScale(8, 8);
        place.preTranslate(-50, -48.5f);
        // Покачивается только вместе с морганием: постоянное движение держало весь экран на 120 кадрах в секунду.
        long phase = moving && time >= BLINK_EVERY ? time % BLINK_EVERY : SWAY;
        if (phase < SWAY) place.preRotate(2.8f * (float) Math.sin(2 * Math.PI * phase / SWAY), 50, 88);
        if (!Hold.draws(self, place)) {
            canvas.save();
            canvas.concat(place);
            paint(canvas, time, 0);
            canvas.restore();
        }
        if (moving) next(self, time);
    }

    /** Время, когда зебра уже нарисована и ничем не шевелит. */
    static final long CALM = GROWN;

    /** disguise: насколько зебра собралась в инкогнито, от 0 до 1 (см. Hold). */
    static void paint(Canvas canvas, long time, float disguise) {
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
            ear(canvas, fill, 36, -14 + twitch - 24 * Leaf.out(disguise * 1.6f), Leaf.out((time - EARS) / (float) POP), rim);
            ear(canvas, fill, 64, 14 + twitch + 24 * Leaf.out(disguise * 1.6f), Leaf.out((time - EARS - 80) / (float) POP), rim);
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
        if (disguise > 0) disguise(canvas, line, fill, disguise);
    }

    /** Сверху по очереди опускаются очки и шляпа. */
    private static void disguise(Canvas canvas, Paint line, Paint fill, float part) {
        float glasses = Leaf.out((part - 0.2f) / 0.3f), hat = Leaf.out((part - 0.52f) / 0.3f);
        if (glasses > 0) {
            canvas.save();
            canvas.translate(0, -34 * (1 - glasses));
            int alpha = (int) (255 * glasses);
            line.setColor(0xFF000000);
            line.setAlpha(alpha);
            line.setStrokeWidth(2.4f);
            canvas.drawLine(28, 34.5f, 72, 34.5f, line);
            for (int x = 41; x <= 59; x += 18) {
                fill.setColor(0xFF000000);
                fill.setAlpha(alpha);
                canvas.drawRoundRect(x - 7.2f, 33.5f, x + 7.2f, 43.5f, 4.6f, 4.6f, fill);
                line.setColor(0xFFFFFFFF);
                line.setAlpha(alpha);
                line.setStrokeWidth(1.3f);
                canvas.drawLine(x - 3.6f, 39.5f, x - 0.8f, 36.4f, line);
            }
            canvas.restore();
        }
        if (hat > 0) {
            canvas.save();
            canvas.translate(0, -40 * (1 - hat));
            canvas.rotate(-7 * hat, 50, 24);
            Path crown = new Path();
            crown.moveTo(37.5f, 24);
            crown.lineTo(41, 7.5f);
            crown.quadTo(42, 3.5f, 46, 5);
            crown.quadTo(50, 6.8f, 54, 5);
            crown.quadTo(58, 3.5f, 59, 7.5f);
            crown.lineTo(62.5f, 24);
            crown.close();
            int alpha = (int) (255 * hat);
            line.setStrokeWidth(2 * RIM);
            line.setColor(0xFF000000);
            line.setAlpha(alpha);
            canvas.drawPath(crown, line);
            line.setStrokeWidth(5 + 2 * RIM);
            canvas.drawLine(27, 25, 73, 25, line);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(alpha);
            canvas.drawPath(crown, fill);
            line.setColor(0xFFFFFFFF);
            line.setAlpha(alpha);
            line.setStrokeWidth(5);
            canvas.drawLine(27, 25, 73, 25, line);
            fill.setColor(0xFF000000);
            fill.setAlpha(alpha);
            canvas.drawRect(38.4f, 17.5f, 61.6f, 20.5f, fill);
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
            if (time < BLINK_EVERY || phase > SWAY + 50) wait = BLINK_EVERY - phase;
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
