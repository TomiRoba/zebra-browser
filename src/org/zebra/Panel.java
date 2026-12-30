package org.zebra;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Боковая панель вкладок: внизу кнопка меню браузера, а выбор «Список / Сетка» не вылезает за край. */
public final class Panel {
    /** Номер кнопки «Вертикальные вкладки» среди вариантов у адресной строки. */
    private static final int TABS = 0;
    /** Меню открывается из панели, и у адресной строки его кнопки нет. */
    public static boolean sMoved;

    private Panel() {}

    /**
     * Кнопки у адресной строки расставили. Меню прячем, только пока рядом есть кнопка панели:
     * без неё до настроек было бы не добраться.
     */
    public static void place(int[] slots, View menu) {
        boolean moved = false;
        for (int slot : slots) moved |= slot == TABS;
        sMoved = moved;
        if (menu != null) menu.setVisibility(moved ? View.GONE : View.VISIBLE);
    }

    /** Панель собрали: ставим кнопку меню справа от кнопки, которая панель закрывает. */
    public static void dress(Activity activity, LinearLayout footer, ImageButton close) {
        LinearLayout.LayoutParams old = (LinearLayout.LayoutParams) close.getLayoutParams();
        int at = footer.indexOfChild(close);
        footer.removeView(close);
        LinearLayout row = new LinearLayout(activity);
        row.addView(close, old);
        ImageButton menu = new Dots(activity);
        menu.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40808080), null, null));
        menu.setContentDescription(activity.getString(R.string.panel_menu));
        menu.setOnClickListener(v -> {
            close.performClick();
            v.post(() -> open(activity));
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(old.width, old.height);
        p.setMarginStart(Math.round(12 * activity.getResources().getDisplayMetrics().density));
        row.addView(menu, p);
        footer.addView(row, at, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Так же меню открывает клавиша «меню» на клавиатуре. */
    private static void open(Activity activity) {
        activity.onKeyDown(KeyEvent.KEYCODE_MENU, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
        activity.onKeyUp(KeyEvent.KEYCODE_MENU, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU));
    }

    private static int id(Context context, String name, String type) {
        return context.getResources().getIdentifier(name, type, context.getPackageName());
    }

    private static boolean night(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int ink(Context context) {
        return night(context) ? 0xFFEEEEEE : 0xFF1B1B1F;
    }

    /** Три точки. Если вышло обновление, на них тот же красный кружок, что был у кнопки меню. */
    private static final class Dots extends ImageButton {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Activity activity;
        private boolean news;

        Dots(Activity activity) {
            super(activity);
            this.activity = activity;
        }

        @Override
        public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            if (!visible || activity == null) return;
            View badge = activity.findViewById(id(activity, "menu_badge", "id"));
            news = badge != null && badge.getVisibility() == VISIBLE;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float dp = getResources().getDisplayMetrics().density;
            float x = getWidth() / 2f, y = getHeight() / 2f;
            paint.setColor(ink(getContext()));
            for (int i = -1; i <= 1; i++) canvas.drawCircle(x, y + i * 6 * dp, 2 * dp, paint);
            paint.setColor(0xFFE5484D);
            if (news) canvas.drawCircle(x + 9 * dp, y - 9 * dp, 4 * dp, paint);
        }
    }

    /** Вместо системного списка, который уходил за край панели: свой, ровно под кнопкой. */
    public static void show(PopupMenu source, View anchor) {
        Context context = anchor.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        boolean night = night(context);
        int ink = ink(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable card = new GradientDrawable();
        card.setColor(night ? 0xFF26262A : Color.WHITE);
        card.setCornerRadius(14 * dp);
        card.setStroke(Math.round(dp), night ? 0xFF3C3C42 : 0xFFD9D9DE);
        list.setBackground(card);
        list.setClipToOutline(true);
        int width = Math.round(168 * dp);
        PopupWindow window = new PopupWindow(list, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setElevation(8 * dp);
        Menu menu = source.getMenu();
        for (int i = 0; i < menu.size(); i++) {
            MenuItem item = menu.getItem(i);
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40808080), null, new GradientDrawable()));
            TextView name = new TextView(context);
            name.setText(item.getTitle());
            name.setTextSize(16);
            name.setTextColor(ink);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (item.isChecked()) {
                TextView mark = new TextView(context);
                mark.setText("✓");
                mark.setTextSize(16);
                mark.setTextColor(ink);
                mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(mark);
            }
            row.setSelected(item.isChecked());
            row.setOnClickListener(v -> {
                window.dismiss();
                menu.performIdentifierAction(item.getItemId(), 0);
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, Math.round(48 * dp)));
        }
        window.showAsDropDown(anchor, 0, Math.round(6 * dp), Gravity.END);
    }
}
