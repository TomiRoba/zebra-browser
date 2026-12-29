package org.zebra;

import android.content.Context;
import android.content.Intent;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/** Распаковывает встроенные расширения и отдаёт их пути для --load-extension. */
public final class Boot {
    private static final String[] NAMES = {"lastik", "cookies", "jump"};

    private Boot() {}

    public static String extensions(Context context) {
        SiteIcons.start(context);
        try {
            seedPreferences(context);
        } catch (Exception e) {
            Log.e("Zebra", "preferences", e);
        }
        new Thread(() -> shortcut(context)).start();
        try {
            File root = new File(context.getFilesDir(), "zebra_extensions");
            StringBuilder paths = new StringBuilder();
            for (String name : NAMES) {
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
        File prefs = new File(context.getDir("chrome", Context.MODE_PRIVATE), "Default/Preferences");
        JSONObject root = new JSONObject();
        if (prefs.exists()) {
            try (InputStream in = new FileInputStream(prefs)) {
                root = new JSONObject(new String(in.readAllBytes(), "UTF-8"));
            }
        }
        child(child(root, "webkit"), "webprefs").put("amoled_dark_backgrounds_enabled", true);
        child(child(root, "profile"), "default_content_setting_values").put("auto_dark_web_content", 1);
        prefs.getParentFile().mkdirs();
        File temp = new File(prefs.getPath() + ".zebra");
        try (FileOutputStream os = new FileOutputStream(temp)) {
            os.write(root.toString().getBytes("UTF-8"));
        }
        if (!temp.renameTo(prefs)) throw new IOException(prefs.getPath());
        mark.createNewFile();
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
