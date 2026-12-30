package org.zebra;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/** Распаковывает встроенные расширения и отдаёт их пути для --load-extension. */
public final class Boot {
    private static final String[] NAMES = {"lastik", "cookies", "jump", "anchor"};
    /** Те, что выключаются в BarSettings, и их id: он получается из ключа в manifest.json расширения. */
    private static final Map<String, String> IDS = Map.of(
            "jump", "klhbfbmpoddoojoedeinblgfflhhndjo",
            "anchor", "hcmdnejcdjochjjpfdialkbloahgceif");

    private Boot() {}

    public static String extensions(Context context) {
        SiteIcons.start(context);
        Lock.start(context);
        smooth(context);
        try {
            seedPreferences(context);
            for (String name : IDS.keySet()) if (on(context, name)) allowIncognito(context, IDS.get(name));
        } catch (Exception e) {
            Log.e("Zebra", "preferences", e);
        }
        new Thread(() -> shortcut(context)).start();
        try {
            File root = new File(context.getFilesDir(), "zebra_extensions");
            StringBuilder paths = new StringBuilder();
            for (String name : NAMES) {
                if (!on(context, name)) continue;
                File dir = new File(root, name);
                unpack(context, name, dir);
                if (paths.length() > 0) paths.append(',');
                paths.append(dir.getAbsolutePath());
            }
            return paths.toString();
        } catch (Exception e) {
            // Браузер должен открыться, даже если расширения не распаковались.
            Log.e("Zebra", "extensions", e);
            return null;
        }
    }

    /**
     * Размытие под панелью и меню пересчитывалось на каждом кадре, и вместо 120 кадров в секунду
     * выходило 30–60. Выключаем один раз; в настройках внешнего вида его можно вернуть.
     */
    private static void smooth(Context context) {
        SharedPreferences settings = context.getSharedPreferences(context.getPackageName() + "_preferences", Context.MODE_PRIVATE);
        if (!settings.contains("Bare.Glass")) settings.edit().putBoolean("Bare.Glass", false).apply();
    }

    /** По долгому нажатию на значок «Зебры» открываются настройки строки поиска. */
    private static void shortcut(Context context) {
        try {
            Intent open = new Intent(context, BarSettings.class).setAction(Intent.ACTION_VIEW);
            context.getSystemService(ShortcutManager.class).addDynamicShortcuts(Collections.singletonList(
                    new ShortcutInfo.Builder(context, "zebra-bar").setShortLabel(context.getString(R.string.bar_shortcut))
                            .setIcon(Icon.createWithResource(context, R.drawable.shortcut_bar)).setIntent(open).build()));
        } catch (Exception e) {
            Log.e("Zebra", "shortcut", e);
        }
    }

    /**
     * Один раз включает затемнение сайтов, у которых нет своей тёмной темы. Работает до старта
     * движка, поэтому файл никто не держит. Дальше настройкой управляет пользователь.
     */
    private static void seedPreferences(Context context) throws Exception {
        File mark = new File(context.getFilesDir(), "zebra_dark_sites");
        if (mark.exists()) return;
        JSONObject root = readPreferences(context);
        child(child(root, "webkit"), "webprefs").put("amoled_dark_backgrounds_enabled", true);
        child(child(root, "profile"), "default_content_setting_values").put("auto_dark_web_content", 1);
        writePreferences(context, root);
        mark.createNewFile();
    }

    /** Один раз разрешает расширению работать в инкогнито; выключенное человеком не трогает. */
    private static void allowIncognito(Context context, String id) throws Exception {
        File mark = new File(context.getFilesDir(), "zebra_incognito_" + id);
        if (mark.exists()) return;
        JSONObject root = readPreferences(context);
        JSONObject one = child(child(child(root, "extensions"), "settings"), id);
        if (!one.has("incognito")) {
            one.put("incognito", true);
            writePreferences(context, root);
        }
        mark.createNewFile();
    }

    /** Включено ли расширение. Меняется в BarSettings, действует со следующего запуска браузера. */
    static boolean on(Context context, String name) {
        return context.getSharedPreferences("zebra", Context.MODE_PRIVATE).getBoolean(name, true);
    }

    static void set(Context context, String name, boolean on) {
        // commit: сразу после этого процесс могут перезапустить.
        context.getSharedPreferences("zebra", Context.MODE_PRIVATE).edit().putBoolean(name, on).commit();
        // Пока расширение выключено, браузер может забыть его разрешения; при включении выдадим заново.
        if (IDS.containsKey(name)) new File(context.getFilesDir(), "zebra_incognito_" + IDS.get(name)).delete();
    }

    private static File preferences(Context context) {
        return new File(context.getDir("chrome", Context.MODE_PRIVATE), "Default/Preferences");
    }

    private static JSONObject readPreferences(Context context) throws Exception {
        File prefs = preferences(context);
        if (!prefs.exists()) return new JSONObject();
        try (InputStream in = new FileInputStream(prefs)) {
            return new JSONObject(new String(in.readAllBytes(), "UTF-8"));
        }
    }

    private static void writePreferences(Context context, JSONObject root) throws Exception {
        File prefs = preferences(context);
        prefs.getParentFile().mkdirs();
        File temp = new File(prefs.getPath() + ".zebra");
        try (FileOutputStream os = new FileOutputStream(temp)) {
            os.write(root.toString().getBytes("UTF-8"));
        }
        if (!temp.renameTo(prefs)) throw new IOException(prefs.getPath());
    }

    private static JSONObject child(JSONObject parent, String name) throws Exception {
        JSONObject value = parent.optJSONObject(name);
        if (value == null) parent.put(name, value = new JSONObject());
        return value;
    }

    private static void unpack(Context context, String name, File dir) throws IOException {
        // Метка с хешем содержимого лежит рядом: обновление APK перепакует только изменившееся.
        String hash;
        try (InputStream in = context.getAssets().open("zebra/" + name + ".sha256")) {
            hash = new String(in.readAllBytes(), "UTF-8").trim();
        }
        File mark = new File(dir.getPath() + "." + hash);
        if (mark.exists()) return;
        File[] siblings = dir.getParentFile().listFiles();
        if (siblings != null) {
            for (File f : siblings) if (f.getName().startsWith(name + ".")) f.delete();
        }
        delete(dir);
        String base = dir.getCanonicalPath() + File.separator;
        try (ZipInputStream zip = new ZipInputStream(context.getAssets().open("zebra/" + name + ".zip"))) {
            byte[] buffer = new byte[65536];
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                File out = new File(dir, e.getName());
                if (!out.getCanonicalPath().startsWith(base)) throw new IOException(e.getName());
                out.getParentFile().mkdirs();
                try (FileOutputStream os = new FileOutputStream(out)) {
                    for (int n; (n = zip.read(buffer)) > 0; ) os.write(buffer, 0, n);
                }
            }
        }
        if (!mark.createNewFile()) throw new IOException(mark.getPath());
    }

    private static void delete(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) delete(c);
        f.delete();
    }
}
