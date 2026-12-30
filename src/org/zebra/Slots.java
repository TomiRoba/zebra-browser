package org.zebra;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

/** Дополнения к кнопкам у адресной строки и к меню; вызывается из кода основы (build.py, dex). */
public final class Slots {
    /** Номер варианта «Убрать кнопку»: у основы заняты 0–18. */
    private static final int NONE = 19;

    // Номера своих ресурсов меняются от сборки к сборке, поэтому код основы берёт их отсюда.
    public static int sNoneName = R.string.slot_none, sNoneIcon = R.drawable.ic_none;
    public static int sMenuName = R.string.menu_edit, sMenuIcon = R.drawable.ic_tune;
    public static int sWidgetName = R.string.menu_widget, sWidgetIcon = R.drawable.ic_widget;

    /** Сколько держать кнопку, чтобы открылся список выбора, мс. */
    private static final int HOLD = 800;
    private static View held;
    private static Runnable waiting;
    private static float downX, downY;

    private Slots() {}

    /**
     * Система решила, что кнопку удерживают. На некоторых телефонах это всего 0,4 секунды, и обычное
     * неторопливое нажатие открывало список выбора вместо самой кнопки. Поэтому ждём ещё.
     */
    public static void hold(View slot, Runnable choose) {
        release();
        held = slot;
        // Второй шаг нужен, если телефон подвис: палец уже отпустили, но об этом ещё не сообщили.
        waiting = () -> {
            waiting = choose;
            slot.postDelayed(choose, 50);
        };
        slot.postDelayed(waiting, Math.max(0, HOLD - 50 - ViewConfiguration.getLongPressTimeout()));
    }

    /** Все касания кнопки: отпустили или увели палец, значит, это не удержание. */
    public static void touch(View slot, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        }
        boolean still = action == MotionEvent.ACTION_MOVE
                && Math.hypot(event.getX() - downX, event.getY() - downY)
                        <= 2 * ViewConfiguration.get(slot.getContext()).getScaledTouchSlop();
        if (!still) release();
    }

    private static void release() {
        if (held != null) held.removeCallbacks(waiting);
        held = null;
        waiting = null;
    }

    /** Кнопку выбрали; пустое место ничем не выдаёт себя, поэтому подсказываем, как её вернуть. */
    public static void chosen(Context context, int choice) {
        if (choice == NONE) Toast.makeText(context, R.string.slot_removed, Toast.LENGTH_LONG).show();
    }

    /**
     * Микрофон в строке поиска показали или спрятали. Основа делает это посреди разметки, и её
     * просьба пересчитать места теряется, поэтому просим ещё раз, когда разметка закончится.
     */
    public static void mic(View mic) {
        if (mic == null || Integer.valueOf(mic.getVisibility()).equals(mic.getTag(R.id.zebra_shown))) return;
        mic.setTag(R.id.zebra_shown, mic.getVisibility());
        mic.post(mic::requestLayout);
    }

    /**
     * В редакторе меню основа рисует ручки «≡» прямо поверх строк, на расстоянии 76–92 dp от края.
     * Отодвигаем от них конец названия, а после редактирования возвращаем отступ на место.
     */
    public static void handles(ListView list, boolean editing) {
        float dp = list.getResources().getDisplayMetrics().density;
        String app = list.getContext().getPackageName();
        int usual = list.getResources().getIdentifier("menu_item_text", "id", app);
        int incognito = list.getResources().getIdentifier("title", "id", app);      // эта строка собрана иначе
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            View found = row.findViewById(usual);
            if (found == null) found = row.findViewById(incognito);
            if (!(found instanceof TextView)) continue;
            TextView text = (TextView) found;
            Object own = text.getTag(R.id.zebra_padding);
            int before = own == null ? text.getPaddingEnd() : (Integer) own, want = before;
            // Многострочные «Готово» и подсказка идут без ручек.
            if (editing && (text.getMaxLines() == 1 || text.getId() == incognito) && row instanceof ViewGroup) {
                Rect box = new Rect(0, 0, text.getWidth(), text.getHeight());
                ((ViewGroup) row).offsetDescendantRectToMyCoords(text, box);
                int left = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? box.left : row.getWidth() - box.right;
                want = Math.max(before, Math.round(100 * dp) - left);
            }
            if (want == text.getPaddingEnd()) continue;
            text.setTag(R.id.zebra_padding, before);
            int end = want;
            // Мы внутри рисования: менять размеры можно только после него.
            text.post(() -> text.setPaddingRelative(text.getPaddingStart(), text.getPaddingTop(), end, text.getPaddingBottom()));
        }
    }
}
