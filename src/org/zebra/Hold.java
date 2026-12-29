package org.zebra;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

/**
 * Удержание зебры на новой вкладке открывает инкогнито; сколько держать, решает человек. Пока палец на месте, вокруг
 * замыкается кольцо, а зебра надевает очки и шляпу; если отпустить раньше, всё отыгрывается назад.
 * Рисуется поверх всего окна: сам логотип обрезал бы кольцо по своим краям.
 */
final class Hold extends Drawable implements View.OnTouchListener, Runnable {
    private static final long BACK = 280, REVEAL = 380, STAY = 380, FADE = 260;
    private static final int COVER = 0xFF131313;
    private static final int IDLE = 0, HOLDING = 1, RETURNING = 2, OPENING = 3;

    private final View view;
    private final Matrix place = new Matrix();
    private final int[] at = new int[2], base = new int[2];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ViewGroup root;
    private int state = IDLE, ticks;
    private long full;
    private long since;
    private float part, from, downX, downY;
    private boolean opened;

    private Hold(View view) {
        this.view = view;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Время удержания в десятых долях секунды. */
    static int tenths(Context c) {
        return prefs(c).getInt("hold", 4);
    }

    static void tenths(Context c, int value) {
        prefs(c).edit().putInt("hold", value).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("zebra", Context.MODE_PRIVATE);
    }

    /** Вызывается при каждом рисовании логотипа; отвечает, рисует ли его сейчас удержание. */
    static boolean draws(Drawable logo, Matrix place) {
        if (!(logo.getCallback() instanceof View)) return false;
        View view = (View) logo.getCallback();
        Object hold = view.getTag(R.id.zebra_hold);
        if (hold == null) {
            // Тот же логотип бывает в приветствии и в настройках: там удерживать нечего.
            int id = view.getId();
            if (id == View.NO_ID || !"search_provider_logo".equals(name(view, id))) return false;
            hold = new Hold(view);
            view.setTag(R.id.zebra_hold, hold);
            view.setOnTouchListener((Hold) hold);
        }
        Hold h = (Hold) hold;
        h.place.set(place);
        return h.state != IDLE;
    }

    private static String name(View view, int id) {
        try {
            return view.getResources().getResourceEntryName(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (state == OPENING) return true;
                downX = event.getRawX();
                downY = event.getRawY();
                start();
                return true;
            case MotionEvent.ACTION_MOVE:
                float slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop() * 1.5f;
                if (Math.hypot(event.getRawX() - downX, event.getRawY() - downY) > slop) release();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                return true;
            default:
                return true;
        }
    }

    private void start() {
        if (root == null) {
            root = (ViewGroup) view.getRootView();
            setBounds(0, 0, root.getWidth(), root.getHeight());
            root.getOverlay().add(this);
        }
        ticks = 0;
        opened = false;
        full = 100L * tenths(view.getContext());
        // Если предыдущее удержание ещё отыгрывается, продолжаем с того же места.
        go(HOLDING, SystemClock.uptimeMillis() - (long) (part * full));
    }

    private void release() {
        if (state != HOLDING) return;
        from = part;
        go(RETURNING, SystemClock.uptimeMillis());
    }

    private void go(int next, long time) {
        state = next;
        since = time;
        view.invalidate();
        view.removeCallbacks(this);
        run();
    }

    /** Один кадр. */
    @Override
    public void run() {
        long time = SystemClock.uptimeMillis() - since;
        if (!view.isAttachedToWindow() && state != OPENING) {
            stop();
            return;
        }
        if (state == HOLDING) {
            part = Math.min(1, time / (float) full);
            if (time / 250 > ticks && part < 1) {
                ticks++;
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            if (part >= 1) {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                state = OPENING;
                since = SystemClock.uptimeMillis();
            }
        } else if (state == RETURNING) {
            part = from * (1 - Leaf.out(time / (float) BACK));
            if (part <= 0.001f) {
                stop();
                return;
            }
        } else if (state == OPENING) {
            if (!opened && time >= REVEAL) {
                opened = true;
                incognito();
            }
            if (time >= REVEAL + STAY + FADE) {
                stop();
                return;
            }
        }
        invalidateSelf();
        root.postOnAnimation(this);
    }

    private void stop() {
        state = IDLE;
        part = 0;
        if (root != null) {
            root.removeCallbacks(this);
            root.getOverlay().remove(this);
            root = null;
        }
        view.invalidate();
    }

    private void incognito() {
        try {
            Context context = view.getContext();
            context.startActivity(new Intent("chromium.shortcut.action.OPEN_NEW_INCOGNITO_TAB")
                    .setClassName(context, "org.chromium.chrome.browser.LauncherShortcutActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            while (context instanceof ContextWrapper && !(context instanceof Activity)) context = ((ContextWrapper) context).getBaseContext();
            if (context instanceof Activity) ((Activity) context).overridePendingTransition(0, 0);
        } catch (RuntimeException e) {
            Log.e("Zebra", "incognito", e);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (root == null) return;
        long now = SystemClock.uptimeMillis();
        float open = state == OPENING ? (now - since) / (float) REVEAL : 0;
        float left = state == OPENING ? 1 - Leaf.out((now - since - REVEAL - STAY) / (float) FADE) : 1;
        // Окно понемногу темнеет, а в конце из зебры раскрывается круг.
        canvas.drawColor((int) (90 * part * left) << 24);
        if (view.isAttachedToWindow()) {
            view.getLocationInWindow(at);
            root.getLocationInWindow(base);
        }
        canvas.save();
        canvas.translate(at[0] - base[0], at[1] - base[1]);
        canvas.concat(place);
        if (open < 1) {
            float grow = 1 + 0.14f * Leaf.out(part) - 0.5f * Leaf.out(open);
            float shake = (float) Math.sin(now / 28.0) * 1.6f * Math.max(0, part - 0.55f) * (state == HOLDING ? 1 : 0);
            canvas.save();
            canvas.scale(grow, grow, 50, 48);
            canvas.rotate(shake * 2, 50, 60);
            Zebra.paint(canvas, Zebra.CALM, part);
            canvas.restore();
            ring(canvas, open);
        }
        if (open > 0) {
            fill.setColor(COVER);
            fill.setAlpha((int) (255 * left));
            float far = 1.05f * (float) Math.hypot(getBounds().width(), getBounds().height()) / place.mapRadius(1);
            canvas.drawCircle(50, 48, far * open * open, fill);
        }
        canvas.restore();
    }

    private void ring(Canvas canvas, float open) {
        float r = 58 + 26 * open;
        RectF box = new RectF(50 - r, 48 - r, 50 + r, 48 + r);
        float show = Math.min(1, part * 8) * (1 - Math.min(1, open));
        line.setStrokeWidth(3);
        line.setColor(0xFF7F7F7F);
        line.setAlpha((int) (70 * show));
        canvas.drawOval(box, line);
        line.setColor(0xFFFFFFFF);
        line.setAlpha((int) (255 * show));
        canvas.drawArc(box, -90, 360 * part, false, line);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
