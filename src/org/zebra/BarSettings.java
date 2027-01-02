package org.zebra;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Настройки строки поиска: сверху предпросмотр на обоях, снизу всё, что можно поменять. В конце время удержания зебры. */
public final class BarSettings extends Activity {
    private static final int[] COLORS = {0xFF000000, 0xFF2B2B2B, 0xFF5A5560, 0xFFFFFFFF, 0xFFE53935, 0xFFFB8C00,
            0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A};
    private static final int WHITE = 0xFFFFFFFF, MUTED = 0xFFA8A8A8, CARD = 0xFF1C1C1C;

    private Bar bar;
    private FrameLayout preview;
    private LinearLayout list;
    private ScrollView scroll;
    private static int left;       // докуда было пролистано в прошлый раз
    private final List<HorizontalScrollView> strips = new ArrayList<>();
    private float dp;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        }
        bar = Bar.load(this);

        LinearLayout root = column();
        preview = new FrameLayout(this);
        preview.setPadding(px(16), 0, px(16), 0);
        root.addView(preview, new LinearLayout.LayoutParams(-1, px(150)));
        scroll = new ScrollView(this);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(0xFF0B0B0B);
        sheet.setCornerRadii(new float[] {px(28), px(28), px(28), px(28), 0, 0, 0, 0});
        scroll.setBackground(sheet);
        scroll.setClipToOutline(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
            scroll.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        Bar.changed = this::show;
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        build();
    }

    @Override
    protected void onPause() {
        super.onPause();
        left = scroll.getScrollY();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Bar.changed = null;
    }

    @Override
    protected void onStop() {
        super.onStop();
        Bar.updateAll(this);
    }

    private void build() {
        int at = scroll.getChildCount() == 0 ? left : scroll.getScrollY();
        int[] sides = strips.stream().mapToInt(View::getScrollX).toArray();
        strips.clear();
        list = column();
        list.setPadding(px(20), px(20), px(20), px(32));

        title(R.string.bar_style);
        chips(getString(R.string.bar_styles).split("\\|"), -1, this::style);
        title(R.string.bar_background);
        colors(bar.color, false, c -> bar.color = c);
        slider(R.string.bar_opacity, 0, 100, bar.opacity, "%", v -> bar.opacity = v);
        toggle(R.string.bar_stripes, bar.stripes, on -> bar.stripes = on);
        title(R.string.bar_ink);
        colors(bar.ink, true, c -> bar.ink = c);

        title(R.string.bar_buttons);
        String[] actions = getString(R.string.bar_actions).split("\\|");
        for (int i = 0; i < Bar.SLOTS.length; i++) {
            int slot = i, now = Bar.number(bar.buttons[i]);
            row(getString(R.string.bar_slot, i + 1), now == 5 ? Bar.host(bar.buttons[i]) : actions[now], () -> pick(slot, actions));
        }
        title(R.string.bar_logo);
        chips(getString(R.string.bar_logos).split("\\|"), bar.logo, i -> bar.logo = i);
        title(R.string.bar_text);
        hint();

        title(0);
        slider(R.string.bar_round, 0, 100, bar.round, "%", v -> bar.round = v);
        slider(R.string.bar_height, 36, 72, bar.height, "", v -> bar.height = v);
        slider(R.string.bar_side, 0, 40, bar.side, "", v -> bar.side = v);
        slider(R.string.bar_stroke, 0, 4, bar.stroke, "", v -> bar.stroke = v);
        slider(R.string.bar_icons, 18, 34, bar.icons, "", v -> bar.icons = v);

        if (Bar.placed(this).length == 0) button(R.string.bar_add, true, this::add);
        button(R.string.bar_reset, false, () -> {
            Bar.reset(this);
            bar = Bar.load(this);
            changed(true);
        });
        title(R.string.hold_title);
        slider(R.string.hold_time, 2, 20, Hold.tenths(this), v -> getString(R.string.hold_value, v / 10f), v -> Hold.tenths(this, v));
        list.addView(text(getString(R.string.hold_note), 14, MUTED));

        title(R.string.jump_title);
        toggle(R.string.jump_on, Boot.on(this, "jump"), on -> extension("jump", on));
        list.addView(text(getString(R.string.jump_note), 14, MUTED));

        title(R.string.links_title);
        toggle(R.string.links_on, Boot.on(this, Links.NAME), on -> Boot.set(this, Links.NAME, on));
        list.addView(text(getString(R.string.links_note), 14, MUTED));

        title(R.string.anchor_title);
        toggle(R.string.anchor_on, Boot.on(this, "anchor"), on -> extension("anchor", on));
        list.addView(text(getString(R.string.anchor_note), 14, MUTED));

        title(R.string.lock_title);
        toggle(R.string.lock_on, Boot.on(this, Lock.NAME), this::lock);
        list.addView(text(getString(Lock.possible(this) ? R.string.lock_note : R.string.lock_none), 14, MUTED));
        scroll.removeAllViews();
        scroll.addView(list);
        scroll.post(() -> {                             // после перестройки всё остаётся на своих местах
            scroll.scrollTo(0, at);
            for (int i = 0; i < sides.length; i++) strips.get(i).scrollTo(sides[i], 0);
        });
        show();
    }

    private void changed(boolean rebuild) {
        bar.save(this);
        if (rebuild) build(); else show();
    }

    private void show() {
        int width = Math.round(getResources().getDisplayMetrics().widthPixels / dp) - 32;
        View view = bar.views(this, width, 80).apply(this, preview);
        for (int id : new int[] {R.id.logo, R.id.hint, R.id.b0, R.id.b1, R.id.b2, R.id.b3}) view.findViewById(id).setOnClickListener(null);
        preview.removeAllViews();
        preview.addView(view, new FrameLayout.LayoutParams(-1, px(80), Gravity.CENTER));
    }

    private void style(int i) {
        int[] color = {0xFF5A5560, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFF000000}, opacity = {75, 100, 100, 100, 0};
        bar.color = color[i];
        bar.opacity = opacity[i];
        bar.stripes = i == 3;
        bar.stroke = i == 4 ? 2 : 0;
        bar.ink = Bar.AUTO;
    }

    private void pick(int slot, String[] actions) {
        String[] values = {Bar.NONE, Bar.VOICE, Bar.PHOTO, Bar.INCOGNITO, Bar.TAB};
        new AlertDialog.Builder(this).setTitle(getString(R.string.bar_slot, slot + 1))
                .setSingleChoiceItems(actions, Bar.number(bar.buttons[slot]), (dialog, which) -> {
                    dialog.dismiss();
                    if (which < values.length) {
                        bar.buttons[slot] = values[which];
                        changed(true);
                    } else {
                        String now = Bar.number(bar.buttons[slot]) == 5 ? bar.buttons[slot] : "";
                        ask(R.string.bar_site, now, InputType.TYPE_TEXT_VARIATION_URI, text -> {
                            String url = text.contains("://") ? text : "https://" + text;
                            Uri uri = Uri.parse(url);
                            String host = uri.getHost();
                            boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
                            if (!web || host == null || !host.contains(".") || Bar.host(url).isEmpty() || url.contains(" ")) return false;
                            bar.buttons[slot] = url;
                            return true;
                        });
                    }
                }).show();
    }

    /** Снять замок может только хозяин телефона, иначе он ничего бы не защищал. */
    private void lock(boolean on) {
        if (on || !Lock.possible(this)) {
            Boot.set(this, Lock.NAME, on);
        } else {
            Lock.ask(this, R.string.lock_off, () -> Boot.set(this, Lock.NAME, false), this::build);
        }
    }

    /** Расширения загружаются при запуске, поэтому предлагаем перезапустить браузер. */
    private void extension(String name, boolean on) {
        Boot.set(this, name, on);
        new AlertDialog.Builder(this).setMessage(R.string.jump_restart)
                .setPositiveButton(R.string.jump_now, (dialog, which) -> {
                    Bar.updateAll(this);
                    startActivity(new Intent().setClassName(this, "org.chromium.chrome.browser.BrowserRestartActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra("org.chromium.chrome.browser.BrowserRestartActivity.main_pid", Process.myPid())
                            .putExtra("org.chromium.chrome.browser.BrowserRestartActivity.restart", true));
                    finish();
                })
                .setNegativeButton(R.string.jump_later, null).show();
    }

    private interface Check {
        boolean accept(String text);
    }

    private void ask(int title, String value, int type, Check check) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | type);
        field.setSingleLine();
        field.setText(value);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(px(20), px(8), px(20), 0);
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setPositiveButton(android.R.string.ok, null).setNegativeButton(android.R.string.cancel, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (check.accept(field.getText().toString().trim())) {
                dialog.dismiss();
                changed(true);
            } else {
                field.setError(getString(R.string.bar_wrong));
            }
        });
        field.requestFocus();
    }

    private void add() {
        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        if (!manager.isRequestPinAppWidgetSupported()
                || !manager.requestPinAppWidget(new ComponentName(this, BarWidget.class), null, null)) {
            Toast.makeText(this, R.string.bar_add_manually, Toast.LENGTH_LONG).show();
        }
    }

    // --- детали экрана ---

    private void title(int text) {
        TextView v = text(text == 0 ? "" : getString(text), 14, MUTED);
        v.setPadding(0, px(text == 0 ? 0 : 22), 0, px(8));
        if (text != 0) v.setAccessibilityHeading(true);
        list.addView(v);
    }

    private void chips(String[] names, int selected, IntConsumer pick) {
        LinearLayout line = strip();
        for (int i = 0; i < names.length; i++) {
            int index = i;
            boolean on = i == selected;
            TextView chip = text(names[i], 15, on ? 0xFF000000 : WHITE);
            chip.setBackground(ripple(on ? WHITE : CARD, 22));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(px(18), 0, px(18), 0);
            chip.setSelected(on);
            chip.setOnClickListener(v -> {
                pick.accept(index);
                changed(true);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(44));
            p.setMarginEnd(px(8));
            line.addView(chip, p);
        }
    }

    private void colors(int selected, boolean auto, IntConsumer pick) {
        LinearLayout line = strip();
        boolean known = false;
        if (auto) {
            known = selected == Bar.AUTO;
            line.addView(swatch(CARD, getString(R.string.bar_auto), known, () -> pick.accept(Bar.AUTO)));
        }
        for (int c : COLORS) {
            known |= c == selected;
            line.addView(swatch(c, null, c == selected, () -> pick.accept(c)));
        }
        View own = swatch(known ? CARD : selected, getString(R.string.bar_custom), !known, null);
        own.setOnClickListener(v -> ask(R.string.bar_colour, selected == Bar.AUTO ? "#" : hex(selected), 0, text -> {
            String value = text.startsWith("#") ? text : "#" + text;
            if (!value.matches("#[0-9a-fA-F]{6}")) return false;
            pick.accept(Color.parseColor(value));
            return true;
        }));
        line.addView(own);
    }

    private static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    private View swatch(int color, String label, boolean on, Runnable pick) {
        TextView v = text(label == null ? "" : label, 12, Color.luminance(color) > 0.4f ? 0xFF000000 : WHITE);
        v.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(22));
        shape.setStroke(px(1), 0xFF4A4A4A);
        LayerDrawable ring = new LayerDrawable(new Drawable[] {shape});
        if (on) {                                       // кольцо с зазором видно и у белого
            GradientDrawable outer = new GradientDrawable();
            outer.setCornerRadius(px(22));
            outer.setStroke(px(2), WHITE);
            ring = new LayerDrawable(new Drawable[] {outer, shape});
            ring.setLayerInset(1, px(5), px(5), px(5), px(5));
        }
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40808080), ring, null));
        v.setMinWidth(px(44));
        v.setPadding(px(label == null ? 0 : 12), 0, px(label == null ? 0 : 12), 0);
        v.setContentDescription(label == null ? hex(color) : label);
        v.setSelected(on);
        if (pick != null) v.setOnClickListener(x -> {
            pick.run();
            changed(true);
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(44));
        p.setMarginEnd(px(10));
        v.setLayoutParams(p);
        return v;
    }

    private void slider(int name, int min, int max, int value, String unit, IntConsumer set) {
        slider(name, min, max, value, v -> v + unit, set);
    }

    private void slider(int name, int min, int max, int value, IntFunction<String> show, IntConsumer set) {
        LinearLayout line = new LinearLayout(this);
        line.setPadding(0, px(14), 0, 0);
        line.addView(text(getString(name), 16, WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        TextView number = text(show.apply(value), 16, MUTED);
        line.addView(number);
        list.addView(line);
        SeekBar seek = new SeekBar(this);
        seek.setMin(min);
        seek.setMax(max);
        seek.setProgress(value);
        seek.setContentDescription(getString(name));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int now, boolean user) {
                if (!user) return;
                set.accept(now);
                number.setText(show.apply(now));
                changed(false);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {}
        });
        list.addView(seek, new LinearLayout.LayoutParams(-1, px(40)));
    }

    private void toggle(int name, boolean on, Consumer<Boolean> set) {
        Switch v = new Switch(this);
        v.setText(name);
        v.setTextSize(16);
        v.setTextColor(WHITE);
        v.setChecked(on);
        v.setOnCheckedChangeListener((b, now) -> {
            set.accept(now);
            changed(false);
        });
        list.addView(v, new LinearLayout.LayoutParams(-1, px(52)));
    }

    private void hint() {
        EditText field = new EditText(this);
        field.setSingleLine();
        field.setText(bar.hint);
        field.setTextSize(16);
        field.setTextColor(WHITE);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(40)});
        field.setContentDescription(getString(R.string.bar_text));
        field.setBackground(ripple(CARD, 14));
        field.setPadding(px(16), 0, px(16), 0);
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                bar.hint = s.toString();
                changed(false);
            }
        });
        list.addView(field, new LinearLayout.LayoutParams(-1, px(52)));
    }

    private void row(String name, String value, Runnable tap) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(px(16), 0, px(16), 0);
        line.setBackground(ripple(CARD, 14));
        line.addView(text(name, 16, WHITE), new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(text(value, 16, MUTED));
        line.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(52));
        p.bottomMargin = px(6);
        list.addView(line, p);
    }

    private void button(int name, boolean main, Runnable tap) {
        TextView v = text(getString(name), 16, main ? 0xFF000000 : WHITE);
        v.setGravity(Gravity.CENTER);
        v.setBackground(ripple(main ? WHITE : CARD, 28));
        v.setOnClickListener(x -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(56));
        p.topMargin = px(main ? 24 : 12);
        list.addView(v, p);
    }

    private LinearLayout strip() {
        HorizontalScrollView side = new HorizontalScrollView(this);
        side.setHorizontalScrollBarEnabled(false);
        side.setClipToPadding(false);
        LinearLayout line = new LinearLayout(this);
        side.addView(line);
        list.addView(side);
        strips.add(side);
        return line;
    }

    private RippleDrawable ripple(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(radius));
        return new RippleDrawable(ColorStateList.valueOf(0x40808080), shape, null);
    }

    private TextView text(String value, int size, int color) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private int px(int value) {
        return Math.round(value * dp);
    }
}
