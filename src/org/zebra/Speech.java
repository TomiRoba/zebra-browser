package org.zebra;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.zip.GZIPInputStream;

/** Распознавание речи tinyasr: работает на телефоне, наружу звук не уходит. Модель скачивается один раз. */
final class Speech {
    static final String AUTO = "auto";
    static final String[] LANGS = {AUTO, "ru", "uz-Latn", "uz-Cyrl", "en", "uk"};
    static final String[] NAMES = {null, "Русский", "O‘zbekcha", "Ўзбекча", "English", "Українська"};
    private static final String FROM =
            "https://raw.githubusercontent.com/dkaraush/tinyasr/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/models/";
    /** Имя файла, размер сжатого файла, его SHA-256. */
    private static final String[] SLAVIC = {"en-ru-uk.tzf", "33400935", "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"};
    private static final String[] UZBEK = {"uz.tzf", "34192850", "525696fb30a35ca5adb5615faec55553f451b9c2aa5401b33fa15bec2ae833b6"};
    private static final String[] PAUSES = {"silero_vad.onnx", "1936861", "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"};

    private static final String[] GUESS = {"tinylid.bin", "3878012", "3c5a84e8ef21c8245f07a9fe1f3ea2c0bf1366b2a2db7ecc26668d491ecf8e79"};

    private Speech() {}

    static native long load(String model, String pauses) throws IOException;

    static native long open(long models, String lang) throws IOException;

    static native byte[] push(long session, float[] pcm, int count);

    static native byte[] finish(long session);

    static native void close(long session);

    static native void free(long models);

    static native long loadGuess(String model, String pauses) throws IOException;

    static native String guess(long model, float[] pcm, int count, String langs, float[] out, boolean exact);

    static native void freeGuess(long model);

    static String lang(Context c) {
        String saved = c.getSharedPreferences("zebra_voice", Context.MODE_PRIVATE).getString("lang", null);
        return saved != null ? saved : AUTO;
    }

    static void lang(Context c, String lang) {
        SharedPreferences.Editor edit = c.getSharedPreferences("zebra_voice", Context.MODE_PRIVATE).edit().putString("lang", lang);
        if (lang.startsWith("uz")) edit.putString("uzbek", lang);
        edit.apply();
    }

    /** Из чего выбирает «Авто». Украинского нет: в начале фразы его путают с русским. */
    static String choices(Context c) {
        return "ru,en," + c.getSharedPreferences("zebra_voice", Context.MODE_PRIVATE).getString("uzbek", "uz-Latn");
    }

    /** Язык, который «Авто» услышало в прошлый раз: с него и начинает. */
    static String last(Context c) {
        String saved = c.getSharedPreferences("zebra_voice", Context.MODE_PRIVATE).getString("last", null);
        if (saved != null) return saved;
        String phone = Locale.getDefault().getLanguage();
        for (String lang : choices(c).split(",")) if (lang.startsWith(phone)) return lang;
        return "ru";
    }

    static void last(Context c, String lang) {
        c.getSharedPreferences("zebra_voice", Context.MODE_PRIVATE).edit().putString("last", lang).apply();
    }

    static String name(String lang) {
        for (int i = 1; i < LANGS.length; i++) if (LANGS[i].equals(lang)) return NAMES[i];
        return lang;
    }

    /** Модель пишет узбекскую латиницу по проекту нового алфавита (ş, ç, ö, ğ); переводим в принятую: sh, ch, o‘, g‘. */
    static String spell(String lang, String text) {
        if (!lang.equals("uz-Latn")) return text;
        return text.replace("ş", "sh").replace("Ş", "Sh").replace("ç", "ch").replace("Ç", "Ch")
                .replace("ö", "o‘").replace("Ö", "O‘").replace("ğ", "g‘").replace("Ğ", "G‘");
    }

    private static String[][] needed(String lang) {
        return lang.equals(AUTO) ? new String[][] {PAUSES, GUESS, SLAVIC, UZBEK} : new String[][] {PAUSES, of(lang)};
    }

    private static String[] of(String lang) {
        return lang.startsWith("uz") ? UZBEK : SLAVIC;
    }

    private static File file(Context c, String[] item) {
        return new File(new File(c.getNoBackupFilesDir(), "zebra_voice"), item[2].substring(0, 8) + "-" + item[0]);
    }

    static File model(Context c, String lang) {
        return file(c, of(lang));
    }

    static File guess(Context c) {
        return file(c, GUESS);
    }

    static File pauses(Context c) {
        return file(c, PAUSES);
    }

    /** Сколько байт ещё нужно скачать для языка; 0, если всё на месте. */
    static int missing(Context c, String lang) {
        int size = 0;
        for (String[] item : needed(lang)) if (!file(c, item).exists()) size += Integer.parseInt(item[1]);
        return size;
    }

    /** Скачивает недостающее; progress получает проценты. */
    static void download(Context c, String lang, IntConsumer progress, BooleanSupplier cancelled) throws Exception {
        int total = missing(c, lang), before = 0;
        for (String[] item : needed(lang)) {
            File file = file(c, item);
            if (file.exists()) continue;
            fetch(item, file, before, total, progress, cancelled);
            before += Integer.parseInt(item[1]);
        }
    }

    private static void fetch(String[] item, File file, int before, int total, IntConsumer progress, BooleanSupplier cancelled)
            throws Exception {
        file.getParentFile().mkdirs();
        File part = File.createTempFile("part", null, file.getParentFile());
        HttpURLConnection net = (HttpURLConnection) new URL(FROM + item[0] + ".gz").openConnection();
        try {
            net.setConnectTimeout(15000);
            net.setReadTimeout(20000);
            net.setRequestProperty("Accept-Encoding", "identity");
            if (net.getResponseCode() != 200) throw new IOException("HTTP " + net.getResponseCode());
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            int[] got = {0};
            // Считаем и хешируем сжатый поток, а на диск пишем уже распакованный.
            InputStream counted = new DigestInputStream(net.getInputStream(), hash) {
                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int n = super.read(b, off, len);
                    if (n > 0) got[0] += n;
                    return n;
                }
            };
            byte[] buffer = new byte[65536];
            try (InputStream in = new GZIPInputStream(counted, 65536); OutputStream out = new BufferedOutputStream(new FileOutputStream(part))) {
                for (int n, last = -1; (n = in.read(buffer)) > 0; ) {
                    if (cancelled.getAsBoolean()) throw new IOException("cancelled");
                    out.write(buffer, 0, n);
                    int percent = (int) ((before + (long) got[0]) * 100 / total);
                    if (percent != last) progress.accept(last = percent);
                }
                while (counted.read(buffer, 0, buffer.length) > 0) { }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : hash.digest()) hex.append(String.format("%02x", b));
            if (!hex.toString().equals(item[2])) throw new IOException("sha256 " + item[0]);
            if (!part.renameTo(file)) throw new IOException(file.getPath());
        } finally {
            net.disconnect();
            part.delete();
        }
    }
}
