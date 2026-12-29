package org.zebra;

import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Полосатое дерево-листок на картинке Ташкента: вырастает, и полосы раскрываются снизу вверх. */
public final class Leaf {
    private static final float STEM_X = 235f, STEM_Y = 840.7f;
    private static final long GROW = 700, STRIPE_DELAY = 45, STRIPE = 320, FIRST_STRIPE = 260;

    private static Path sBody;
    /** Полосы по порядку от черешка; у каждой своя точка у средней жилки. */
    private static List<Path> sStripes;
    private static List<float[]> sRoots;

    private Leaf() {}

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
            if (open <= 0) continue;
            float[] root = sRoots.get(i);
            canvas.save();
            canvas.scale(open, open, root[0], root[1]);
            canvas.drawPath(sStripes.get(i), p);
            canvas.restore();
        }
        canvas.restore();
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
