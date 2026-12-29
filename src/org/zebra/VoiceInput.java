package org.zebra;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Окно голосового ввода. Отвечает так же, как системное ACTION_RECOGNIZE_SPEECH, но слушает сама «Зебра». */
public final class VoiceInput extends Activity {
    private static final int RATE = 16000, STEP = RATE / 10, WHITE = 0xFFFFFFFF, MUTED = 0xFFA8A8A8, CARD = 0xFF1C1C1C;
    private static final int SILENCE = 80, LIMIT = 600;         // в шагах по 0,1 с

    /** SURE: после стольких секунд речи язык больше не перепроверяем. Короче SHORT и с уверенностью ниже DOUBT он ненадёжен. */
    private static final float SURE = 4, SHORT = 1.5f, DOUBT = 0.2f;

    /** Одно прослушивание или скачивание; старое отменяется при смене языка. */
    private static final class Job {
        volatile boolean cancelled, enough;
    }

    private Job job = new Job();
    private TextView status, text;
    private ImageView mic;
    private LinearLayout chips;
    private Runnable tap;
    private float dp;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        dp = getResources().getDisplayMetrics().density;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        getWindow().setDimAmount(0.5f);
        setResult(RESULT_CANCELED);
        layout();
        prepare();
    }

    @Override
    protected void onStop() {
        super.onStop();
        job.cancelled = true;                                   // в фоне микрофон не держим
        if (!isFinishing()) finish();
    }

    private void layout() {
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setClickable(true);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(0xFF0B0B0B);
        sheet.setCornerRadii(new float[] {px(28), px(28), px(28), px(28), 0, 0, 0, 0});
        panel.setBackground(sheet);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            panel.setPadding(px(20), px(24), px(20), px(20) + insets.getSystemWindowInsetBottom());
            return insets;
        });

        status = label(15, MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(status);
        text = label(24, WHITE);
        text.setMinLines(2);
        text.setMaxLines(4);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = px(12);
        panel.addView(text, p);
        mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_voice);
        mic.setColorFilter(0xFF000000);
        mic.setPadding(px(22), px(22), px(22), px(22));
        mic.setBackground(round(WHITE, 40));
        mic.setOnClickListener(v -> {
            if (tap != null) tap.run();
        });
        p = new LinearLayout.LayoutParams(px(76), px(76));
        p.topMargin = px(24);
        p.bottomMargin = px(28);
        panel.addView(mic, p);
        HorizontalScrollView side = new HorizontalScrollView(this);
        side.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        side.addView(chips);
        panel.addView(side);
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void languages(String now) {
        chips.removeAllViews();
        for (int i = 0; i < Speech.LANGS.length; i++) {
            String lang = Speech.LANGS[i];
            boolean on = lang.equals(now);
            TextView chip = label(15, on ? 0xFF000000 : WHITE);
            chip.setText(i == 0 ? getString(R.string.bar_auto) : Speech.NAMES[i]);
            chip.setPadding(px(16), 0, px(16), 0);
            chip.setBackground(round(on ? WHITE : CARD, 22));
            chip.setSelected(on);
            chip.setOnClickListener(v -> {
                if (on) return;
                Speech.lang(this, lang);
                prepare();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(44));
            p.setMarginEnd(px(8));
            chips.addView(chip, p);
        }
    }

    /** Проверяет модель и разрешение, затем слушает. */
    private void prepare() {
        job.cancelled = true;
        job = new Job();
        String lang = Speech.lang(this);
        languages(lang);
        text.setText("");
        mic.setAlpha(1f);
        mic.animate().cancel();
        mic.setScaleX(1);
        mic.setScaleY(1);
        int size = Speech.missing(this, lang);
        if (size > 0) {
            say(R.string.voice_offline, getString(R.string.voice_download, Math.round(size / 1048576f)), R.drawable.ic_download, () -> download(lang));
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say(R.string.voice_allow, "", R.drawable.ic_voice, this::ask);
            ask();
        } else {
            listen(lang);
        }
    }

    private void ask() {
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (results.length == 0) return;                        // запрос прервали, спросим по нажатию
        if (results[0] == PackageManager.PERMISSION_GRANTED) {
            prepare();
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            say(R.string.voice_denied, "", R.drawable.ic_voice, () -> startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
        }
    }

    private void say(int message, String big, int icon, Runnable action) {
        status.setText(message);
        text.setText(big);
        mic.setImageResource(icon);
        mic.setContentDescription(big.isEmpty() ? getString(message) : big);
        tap = action;
    }

    private void download(String lang) {
        Job mine = job;
        say(R.string.voice_loading, "0%", R.drawable.ic_download, null);
        mic.setAlpha(0.4f);
        new Thread(() -> {
            try {
                Speech.download(this, lang, percent -> show(mine, () -> text.setText(percent + "%")), () -> mine.cancelled);
                show(mine, this::prepare);
            } catch (Exception e) {
                Log.w("Zebra", "voice model", e);
                show(mine, () -> {
                    mic.setAlpha(1f);
                    say(R.string.voice_no_network, "", R.drawable.ic_download, () -> download(lang));
                });
            }
        }, "zebra-voice-model").start();
    }

    private void show(Job mine, Runnable action) {
        runOnUiThread(() -> {
            if (!mine.cancelled) action.run();
        });
    }

    private void listen(String lang) {
        Job mine = job;
        say(R.string.bar_say, "", R.drawable.ic_voice, () -> mine.enough = true);
        new Thread(() -> {
            String said = null;
            try {
                said = recognize(mine, lang);
            } catch (Exception | LinkageError e) {
                Log.e("Zebra", "voice", e);
            }
            String result = said;
            show(mine, () -> {
                if (result == null) say(R.string.voice_failed, "", R.drawable.ic_voice, this::prepare);
                else if (result.isEmpty()) say(R.string.voice_silence, "", R.drawable.ic_voice, this::prepare);
                else done(result);
            });
        }, "zebra-voice").start();
    }

    private void done(String said) {
        setResult(RESULT_OK, new Intent()
                .putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, new ArrayList<>(Collections.singletonList(said)))
                .putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, new float[] {1f}));
        finish();
    }

    /** Слушает до конца фразы и возвращает текст. */
    @SuppressLint("MissingPermission")
    private String recognize(Job mine, String lang) throws Exception {
        System.loadLibrary("zebravoice");
        boolean auto = lang.equals(Speech.AUTO);
        AudioManager sound = getSystemService(AudioManager.class);
        AudioFocusRequest quiet = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).build();
        AudioRecord record = null;
        long guess = 0;
        Listener ear = new Listener(auto ? Speech.last(this) : lang);
        try {
            // Пишем сразу, с запасом в 10 секунд: слова, сказанные во время загрузки модели, не пропадут.
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT, RATE * 10 * 4);
            if (record.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("AudioRecord");
            sound.requestAudioFocus(quiet);
            record.startRecording();
            ear.open();
            if (auto) guess = Speech.loadGuess(Speech.guess(this).getPath(), Speech.pauses(this).getPath());
            boolean known = !auto, heard = false;
            for (int step = 1; step <= LIMIT && !mine.cancelled && !mine.enough; step++) {
                int n = record.read(ear.pcm, ear.count, STEP, AudioRecord.READ_BLOCKING);
                if (n <= 0) throw new IllegalStateException("read " + n);
                float peak = 0;
                for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs(ear.pcm[ear.count + i]));
                float loud = 1 + Math.min(0.3f, peak);
                show(mine, () -> mic.animate().scaleX(loud).scaleY(loud).setDuration(100));
                ear.count += n;
                ear.push(ear.count - n, n);
                // Первые секунды язык уточняется, пока его не станет слышно уверенно.
                if (auto && step % 3 == 0 && ear.speech < SURE) {
                    ear.check(guess, false);
                    if (!known && ear.speech >= 1) known = true;
                }
                String now = ear.text();
                heard |= !now.isEmpty();
                if (known) {
                    String name = auto ? Speech.name(ear.lang) : null;
                    show(mine, () -> {
                        text.setText(now);
                        if (name != null) status.setText(name);
                    });
                }
                if (ear.ended && ear.said.length() > 0) break;          // текст приходит чуть позже сигнала о конце
                if (step >= SILENCE && !heard) break;
            }
            if (mine.cancelled) return "";
            record.stop();
            if (auto) {
                ear.check(guess, true);                 // по всей фразе язык слышно лучше всего
                Speech.last(this, ear.lang);
            }
            ear.finish();
            // Поисковику точка в конце не нужна.
            return Speech.spell(ear.lang, ear.said.toString().trim()).replaceAll("[.…]+$", "");
        } finally {
            if (record != null) record.release();
            sound.abandonAudioFocusRequest(quiet);
            ear.close();
            Speech.freeGuess(guess);
        }
    }

    /** Одна фраза: хранит звук, чтобы переслушать его, если язык оказался другим. */
    private final class Listener {
        final float[] pcm = new float[(LIMIT + 1) * STEP], sure = new float[2];
        final StringBuilder said = new StringBuilder();
        final Map<String, Long> models = new HashMap<>();
        String lang, draft = "";
        int count;
        float speech;
        boolean ended;
        private long session;

        Listener(String lang) {
            this.lang = lang;
        }

        void open() throws IOException {
            String file = Speech.model(VoiceInput.this, lang).getPath();
            Long model = models.get(file);
            if (model == null) models.put(file, model = Speech.load(file, Speech.pauses(VoiceInput.this).getPath()));
            session = Speech.open(model, lang);
        }

        void push(int from, int size) throws JSONException {
            hear(Speech.push(session, from == 0 && size == count ? pcm : Arrays.copyOfRange(pcm, from, from + size), size));
        }

        void finish() throws JSONException {
            hear(Speech.finish(session));
        }

        private void hear(byte[] json) throws JSONException {
            String[] open = {null};
            ended |= events(json, said, open);
            if (open[0] != null) draft = open[0];
        }

        String text() {
            return Speech.spell(lang, (said + " " + draft).trim());
        }

        /** Слушает, какой это язык; если другой, распознаёт фразу заново с начала. */
        void check(long guess, boolean last) throws IOException, JSONException {
            String choices = Speech.choices(VoiceInput.this), now = Speech.guess(guess, pcm, count, choices, sure, false);
            speech = sure[1];
            if (speech < SHORT && sure[0] < DOUBT) {
                if (!last) return;
                now = Speech.guess(guess, pcm, count, choices, sure, true);
            }
            if (now == null || now.equals(lang)) return;
            Speech.close(session);
            session = 0;
            lang = now;
            said.setLength(0);
            draft = "";
            ended = false;
            open();
            for (int at = 0; at < count; at += STEP) push(at, Math.min(STEP, count - at));
        }

        void close() {
            Speech.close(session);
            for (long model : models.values()) Speech.free(model);
        }
    }

    /** Разбирает ответ tinyasr: готовые слова дописывает в said, черновик кладёт в open. true: фраза закончена. */
    static boolean events(byte[] json, StringBuilder said, String[] open) throws JSONException {
        if (json == null) return false;
        JSONArray list = new JSONArray(new String(json, StandardCharsets.UTF_8));
        boolean end = false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject event = list.getJSONObject(i);
            switch (event.getString("type")) {
                case "commit":
                    words(event.getJSONArray("words"), said);
                    if (open[0] == null) open[0] = "";
                    break;
                case "partial":
                    StringBuilder draft = new StringBuilder();
                    words(event.getJSONArray("open"), draft);
                    words(event.getJSONArray("tail"), draft);
                    open[0] = draft.toString();
                    break;
                case "eou":
                    end = event.getDouble("p") > 0.5;
                    break;
                default:
            }
        }
        return end;
    }

    private static void words(JSONArray words, StringBuilder to) throws JSONException {
        for (int i = 0; i < words.length(); i++) {
            JSONObject word = words.getJSONObject(i);
            if (to.length() > 0 && !word.optBoolean("join")) to.append(' ');
            to.append(word.getString("text"));
        }
    }

    private RippleDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(px(radius));
        return new RippleDrawable(ColorStateList.valueOf(0x40808080), shape, null);
    }

    private TextView label(int size, int color) {
        TextView v = new TextView(this);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private int px(int value) {
        return Math.round(value * dp);
    }
}
