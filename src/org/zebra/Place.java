package org.zebra;

import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.View;
import java.util.HashMap;
import java.util.Map;

/** Помнит, докуда пролистан каждый раздел настроек: после случайного выхода список открывается на том же месте. */
public final class Place {
    private static final long KEEP = 30 * 60_000;      // через полчаса настройки снова открываются сверху

    private static final class Saved {
        final SparseArray<Parcelable> state = new SparseArray<>();
        long time;
    }

    private static final Map<String, Saved> PAGES = new HashMap<>();

    private Place() {}

    public static void page(Object fragment, Bundle args, View list) {
        if (list != null) keep(fragment.getClass().getName() + (args == null ? "" : args.toString()), list);
    }

    private static void keep(String key, View list) {
        Saved old = PAGES.get(key);
        boolean fresh = old != null && SystemClock.elapsedRealtime() - old.time < KEEP;
        if (fresh) list.restoreHierarchyState(old.state);
        boolean[] waiting = {fresh};
        list.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            // Первая раскладка тоже приходит сюда: пока списка нет на экране, запоминать нечего.
            if (!view.isLaidOut() || !view.isShown()) return;
            if (waiting[0]) {
                // При открытии настроек список раскладывается дважды и теряет место, поэтому возвращаем ещё раз.
                waiting[0] = false;
                view.post(() -> {
                    view.restoreHierarchyState(old.state);
                    view.requestLayout();
                });
                return;
            }
            Saved now = new Saved();
            now.time = SystemClock.elapsedRealtime();
            view.saveHierarchyState(now.state);
            PAGES.put(key, now);
        });
    }
}
