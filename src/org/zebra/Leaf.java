package org.zebra;

import android.animation.ValueAnimator;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Листок «Зебры». Вырастает из черешка, полосы раскрываются от черешка к кончику, а потом
 * изредка пробегают волной. Рост показывается не чаще раза в полчаса, чтобы не надоедать
 * на каждой новой вкладке.
 */
public final class Leaf {
    private static final float STEM_X = 235f, STEM_Y = 840.7f;
    private static final long GROW = 700, STRIPE_DELAY = 45, STRIPE = 320, FIRST_STRIPE = 260;
    private static final long WINK_EVERY = 9000, WINK = 420;
    /** Последние полосы отстают от первых: на столько дольше идёт волна и рост. */
    private static final long WINK_TAIL = 14 * 30, GROWN = FIRST_STRIPE + 14 * STRIPE_DELAY + STRIPE;
    private static final WeakHashMap<Drawable, Runnable> sRedraws = new WeakHashMap<>();
    private static final long AFTER_SPLASH = 200;
    private static final long REPLAY_AFTER = 30 * 60 * 1000;

    private static Path sBody;
    /** Полосы по порядку от черешка; у каждой своя точка у средней жилки. */
    private static List<Path> sStripes;
    private static List<float[]> sRoots;
    private static long sStart = -1;
    private static long sLastDraw;

    private Leaf() {}

    /** Вызывается из класса логотипа вместо его собственного рисования. */
    public static void draw(Canvas canvas, Drawable self, Drawable word, AssetManager assets,
            float width, float height, float x, float y, float scale, float sway) {
        Rect bounds = self.getBounds();
        if (bounds.isEmpty()) return;
        if (word != null) {
            word.setBounds(bounds);
            word.draw(canvas);
        }
        if (!load(assets)) return;
        long now = SystemClock.uptimeMillis();
        if (sStart < 0 && Build.VERSION.SDK_INT >= 31) {
            // Рост уже показала заставка Android (tools/splash.py): продолжаем с волны.
            sStart = now - WINK_EVERY + AFTER_SPLASH;
        } else if (sStart < 0 || (now - sStart > REPLAY_AFTER && now - sLastDraw > 1000)) {
            sStart = now;
        }
        sLastDraw = now;
        long time = ValueAnimator.areAnimatorsEnabled() ? now - sStart : Long.MAX_VALUE / 2;
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / width, bounds.height() / height);
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        paint(canvas, time, 2.8f * sway, 0xFF000000, 0xFFFFFFFF);
        canvas.restore();
        if (ValueAnimator.areAnimatorsEnabled()) next(self, time);
    }

    /** Просит следующий кадр сам, иначе рост или волна замрут на полпути. */
    private static void next(Drawable self, long time) {
        long left = 0;
        if (time >= GROWN) {
            long phase = time % WINK_EVERY;
            boolean winking = time >= WINK_EVERY && phase <= WINK + WINK_TAIL;
            if (!winking) left = WINK_EVERY - phase;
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
        self.scheduleSelf(redraw, SystemClock.uptimeMillis() + Math.max(left, 16));
    }

    /** Рисует лист в его собственных координатах; time — миллисекунды с начала роста. */
    static void paint(Canvas canvas, long time, float degrees, int body, int stripe) {
        float grow = out(time / (float) GROW);
        if (grow <= 0) return;
        canvas.save();
        canvas.translate(STEM_X, STEM_Y);
        canvas.rotate(degrees - 22 * (1 - grow));
        canvas.scale(grow, grow);
        canvas.translate(-STEM_X, -STEM_Y);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(body);
        canvas.drawPath(sBody, p);
        p.setColor(stripe);
        for (int i = 0; i < sStripes.size(); i++) {
            float open = out((time - FIRST_STRIPE - i * STRIPE_DELAY) / (float) STRIPE);
            if (time < Long.MAX_VALUE / 4) open *= 1 - 0.75f * wink(time - i * 30L);
            if (open <= 0) continue;
            float[] root = sRoots.get(i);
            canvas.save();
            canvas.scale(open, open, root[0], root[1]);
            canvas.drawPath(sStripes.get(i), p);
            canvas.restore();
        }
        canvas.restore();
    }

    private static float wink(long time) {
        if (time < WINK_EVERY) return 0;
        float t = (time % WINK_EVERY) / (float) WINK;
        return t >= 1 ? 0 : (float) Math.sin(Math.PI * t);
    }

    /** Быстрое начало, мягкая остановка. */
    static float out(float t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        float r = 1 - t;
        return 1 - r * r * r * r;
    }

    static boolean load(AssetManager assets) {
        if (sBody != null) return true;
        try (InputStream in = assets.open("zebra/leaf.txt")) {
            String[] parts = new String(in.readAllBytes(), "UTF-8").split("\n");
            String[] stripes = parts[1].trim().split("(?=M )");
            List<Path> paths = new ArrayList<>();
            List<float[]> roots = new ArrayList<>();
            // В файле сначала одна сторона листа, потом другая: чередуем их.
            int half = stripes.length / 2;
            for (int i = 0; i < stripes.length; i++) {
                String s = stripes[i % 2 == 0 ? i / 2 : half + i / 2];
                String[] t = s.trim().split("\\s+");
                paths.add(parse(s));
                roots.add(new float[] {Float.parseFloat(t[1]), Float.parseFloat(t[2])});
            }
            sStripes = paths;
            sRoots = roots;
            sBody = parse(parts[0]);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Понимает только «M x y L x y … Z»: так пишет tools/leaf.py. */
    private static Path parse(String svg) {
        Path path = new Path();
        String[] t = svg.trim().split("\\s+");
        for (int i = 0; i < t.length; i++) {
            if (t[i].equals("Z")) {
                path.close();
                continue;
            }
            float x = Float.parseFloat(t[i + 1]);
            float y = Float.parseFloat(t[i + 2]);
            if (t[i].equals("M")) path.moveTo(x, y); else path.lineTo(x, y);
            i += 2;
        }
        return path;
    }
}
