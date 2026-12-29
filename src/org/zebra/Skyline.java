package org.zebra;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import java.io.InputStream;

/** Ташкент в полоску: купол Чорсу, телебашня, медресе и листки «Зебры» вместо деревьев. */
public final class Skyline {
    private static final float W = 400, H = 136, GROUND = 122;
    private static Path sLeaf;
    private static Path sVeins;

    private Skyline() {}

    public static void draw(View view, Canvas canvas) {
        boolean night = (view.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        Paint ink = paint(night ? 0xFFF2F2F2 : 0xFF000000);
        Paint gap = paint(night ? 0xFF1A1A1A : 0xFFFFFFFF);
        float scale = Math.min(view.getWidth() / W, view.getHeight() / H);
        canvas.save();
        canvas.translate((view.getWidth() - W * scale) / 2, view.getHeight() - H * scale);
        canvas.scale(scale, scale);
        dome(canvas, ink, gap);
        tower(canvas, ink);
        madrasah(canvas, ink, gap);
        for (float[] tree : new float[][] {{22, 40}, {172, 34}, {246, 38}, {378, 44}}) {
            tree(view, canvas, ink, gap, tree[0], tree[1]);
        }
        canvas.drawRect(0, GROUND, W, GROUND + 2, ink);
        // Пешеходная «зебра».
        for (float x = 4; x < W - 8; x += 16) {
            Path stripe = new Path();
            stripe.moveTo(x + 3, GROUND + 5);
            stripe.lineTo(x + 11, GROUND + 5);
            stripe.lineTo(x + 8, H);
            stripe.lineTo(x, H);
            stripe.close();
            canvas.drawPath(stripe, ink);
        }
        canvas.restore();
    }

    private static Paint paint(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    /** Купол рынка Чорсу: полосы сходятся к вершине. */
    private static void dome(Canvas c, Paint ink, Paint gap) {
        float x = 97, top = 42, base = 100;
        c.save();
        c.clipRect(0, 0, W, base);
        for (int i = 0; i < 8; i++) {
            float half = 54 * (1 - i / 8f);
            c.drawOval(new RectF(x - half, top, x + half, base * 2 - top), i % 2 == 0 ? ink : gap);
        }
        c.restore();
        c.drawRect(x - 58, base, x + 58, base + 4, ink);
        for (float a = x - 54; a < x + 50; a += 12) c.drawRect(a, base + 7, a + 6, GROUND, ink);
        c.drawRect(x - 5, top - 6, x + 5, top + 2, ink);
        c.drawRect(x - 1, top - 14, x + 1, top - 5, ink);
    }

    private static void tower(Canvas c, Paint ink) {
        float x = 209;
        Path mast = new Path();
        mast.moveTo(x - 0.7f, 0);
        mast.lineTo(x + 0.7f, 0);
        mast.lineTo(x + 4, GROUND);
        mast.lineTo(x - 4, GROUND);
        mast.close();
        c.drawPath(mast, ink);
        Paint leg = new Paint(ink);
        leg.setStrokeWidth(3);
        c.drawLine(x, 74, x - 19, GROUND, leg);
        c.drawLine(x, 74, x + 19, GROUND, leg);
        c.drawRoundRect(new RectF(x - 8, 54, x + 8, 59), 2, 2, ink);
        c.drawRoundRect(new RectF(x - 6, 62, x + 6, 66), 2, 2, ink);
        c.drawRoundRect(new RectF(x - 4, 30, x + 4, 33), 1, 1, ink);
    }

    private static void madrasah(Canvas c, Paint ink, Paint gap) {
        float x = 312;
        c.drawRect(x - 44, 88, x + 44, GROUND, ink);
        c.drawRect(x - 24, 58, x + 24, GROUND, ink);
        arch(c, gap, x, 68, 15);
        arch(c, ink, x, 82, 8);
        arch(c, gap, x - 34, 98, 5);
        arch(c, gap, x + 34, 98, 5);
        for (float m : new float[] {x - 48, x + 48}) {
            // Минареты в горизонтальную полоску.
            c.drawRect(m - 4, 52, m + 4, GROUND, ink);
            for (float y = 60; y < GROUND - 4; y += 9) c.drawRect(m - 4, y, m + 4, y + 4, gap);
            c.drawOval(new RectF(m - 6, 42, m + 6, 58), ink);
        }
    }

    /** Стрельчатая арка от вершины top до земли. */
    private static void arch(Canvas c, Paint p, float x, float top, float half) {
        Path a = new Path();
        a.moveTo(x - half, GROUND);
        a.lineTo(x - half, top + half * 1.3f);
        a.quadTo(x - half * 0.8f, top + half * 0.4f, x, top);
        a.quadTo(x + half * 0.8f, top + half * 0.4f, x + half, top + half * 1.3f);
        a.lineTo(x + half, GROUND);
        a.close();
        c.drawPath(a, p);
    }

    private static void tree(View view, Canvas c, Paint ink, Paint gap, float x, float height) {
        if (sLeaf == null) {
            try (InputStream in = view.getContext().getAssets().open("zebra/leaf.txt")) {
                String[] parts = new String(in.readAllBytes(), "UTF-8").split("\n");
                sVeins = parse(parts[1]);
                sLeaf = parse(parts[0]);
            } catch (Exception e) {
                return;
            }
        }
        c.drawRect(x - 1, GROUND - 8, x + 1, GROUND, ink);
        c.save();
        // Черешок листка стоит в точке (235, 840.7), сам лист наклонён примерно на 41°.
        c.translate(x, GROUND - 6);
        c.scale(height / 861, height / 861);
        c.rotate(-41.5f);
        c.translate(-235, -840.7f);
        c.drawPath(sLeaf, ink);
        c.drawPath(sVeins, gap);
        c.restore();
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
