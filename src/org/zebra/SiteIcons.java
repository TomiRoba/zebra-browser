package org.zebra;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Логотипы сайтов для ярлыков. Основа рисует букву, если сама картинку не нашла, а на сервисы
 * Google за ней не ходит. Берём логотип прямо с сайта, на который ведёт ярлык, и храним в кэше.
 */
public final class SiteIcons {
    /** Кому отдать логотип, когда он скачается. */
    public interface Ready {
        void ready(Bitmap icon);
    }

    private static final int SIDE = 192, GOOD = 96, SMALL = 16;       // меньше GOOD основа рисует мелко
    private static final long RETRY = 24L * 60 * 60 * 1000;
    private static final int MAX_PAGE = 1 << 20, MAX_IMAGE = 2 << 20;
    private static final String PHONE = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36";
    private static final String AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36";
    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PART = Pattern.compile("\\b(rel|href|sizes)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", Pattern.CASE_INSENSITIVE);

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newFixedThreadPool(3);
    private static final Map<String, Bitmap> MEMORY = new HashMap<>();             // оба только из главного потока
    private static final Map<String, List<Ready>> WAITING = new HashMap<>();
    private static Context sContext;

    private SiteIcons() {}

    /** Контекст нужен до первого ярлыка; вызывается при запуске браузера. */
    static void start(Context context) {
        sContext = context.getApplicationContext() == null ? context : context.getApplicationContext();
    }

    /** Для ярлыков на новой вкладке: отдаёт то, что уже есть, а если это буква или мелочь, ищет логотип. */
    public static Bitmap better(Ready ready, String url, Bitmap own) {
        if (own != null && own.getWidth() >= GOOD || sContext == null) return own;
        Bitmap icon = get(sContext, url, ready);
        return icon == null ? own : icon;
    }

    /** Логотип из кэша; если его нет, вернёт null и позовёт ready, когда скачает. Только из главного потока. */
    static Bitmap get(Context context, String url, Ready ready) {
        Uri uri = Uri.parse(url);
        String host = uri.getHost(), scheme = uri.getScheme();
        if (host == null || !("https".equals(scheme) || "http".equals(scheme))) return null;
        String key = key(host);
        Bitmap icon = MEMORY.get(key);
        if (icon != null) return icon;
        File file = new File(new File(context.getCacheDir(), "site_logos2"), key);
        if (file.length() > 0) icon = BitmapFactory.decodeFile(file.getPath());
        if (icon != null) {
            MEMORY.put(key, icon);
            return icon;
        }
        // Пустой файл: недавно искали и не нашли.
        if (file.exists() && Math.abs(System.currentTimeMillis() - file.lastModified()) < RETRY) return null;
        List<Ready> list = WAITING.get(key);
        if (list != null) {
            list.add(ready);
            return null;
        }
        list = new ArrayList<>();
        list.add(ready);
        WAITING.put(key, list);
        WORK.execute(() -> {
            Bitmap found = null;
            boolean answered = false;
            try {
                Set<String> tried = new HashSet<>();
                Bitmap raw = find(url, AGENT, tried);
                if (raw == null || raw.getWidth() < GOOD) {     // у многих сайтов крупный логотип есть только в мобильной версии
                    Bitmap phone = find(url, PHONE, tried);
                    if (raw == null || phone != null && phone.getWidth() > raw.getWidth()) raw = phone;
                }
                if (raw != null && Math.min(raw.getWidth(), raw.getHeight()) < SMALL) raw = null;
                answered = true;
                if (raw != null) found = card(raw);
                save(file, found);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w("Zebra", "site icon: " + e.getClass().getSimpleName() + (answered ? " (save)" : ""));
            }
            Bitmap result = found;
            MAIN.post(() -> {
                List<Ready> all = WAITING.remove(key);
                if (result == null) return;
                MEMORY.put(key, result);
                for (Ready one : all) one.ready(result);
            });
        });
        return null;
    }

    private static final class Link {
        final String url;
        final int size;

        Link(String url, int size) {
            this.url = url;
            this.size = size;
        }
    }

    /** null, если сайт ответил, но логотипа у него нет; исключение, если до сайта не дошли. */
    private static Bitmap find(String url, String agent, Set<String> tried) throws IOException {
        URL[] at = {new URL(url)};
        String page = new String(load(at, MAX_PAGE, agent, null), "UTF-8");
        List<Link> links = new ArrayList<>();
        String manifest = null;
        for (Matcher m = LINK.matcher(page); m.find(); ) {
            String rel = "", href = null, sizes = "";
            for (Matcher p = PART.matcher(m.group()); p.find(); ) {
                String value = p.group(2);
                if (value.startsWith("\"") || value.startsWith("'")) value = value.substring(1, value.length() - 1);
                value = Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim();
                switch (p.group(1).toLowerCase()) {
                    case "rel": rel = value.toLowerCase(); break;
                    case "href": href = value; break;
                    default: sizes = value;
                }
            }
            if (href == null || href.isEmpty()) continue;
            if (rel.equals("manifest")) manifest = href;
            // Логотип для iPhone рассчитан на плитку, по умолчанию он крупный.
            else if (rel.contains("apple-touch-icon")) links.add(new Link(href, size(sizes, 120)));
            else if (rel.equals("icon") || rel.equals("shortcut icon")) links.add(new Link(href, size(sizes, 40)));
        }
        if (manifest != null && best(links) < SIDE) {
            try {
                URL[] base = {new URL(at[0], manifest)};
                JSONArray icons = new JSONObject(new String(load(base, MAX_PAGE, agent, null), "UTF-8")).optJSONArray("icons");
                for (int i = 0; icons != null && i < icons.length(); i++) {
                    JSONObject icon = icons.getJSONObject(i);
                    if (!icon.optString("purpose", "any").contains("any")) continue;
                    links.add(new Link(new URL(base[0], icon.getString("src")).toString(), size(icon.optString("sizes"), 0)));
                }
            } catch (IOException | org.json.JSONException ignored) {
                // Без манифеста хватит и ссылок со страницы.
            }
        }
        links.add(new Link("/apple-touch-icon.png", 60));
        links.add(new Link("/favicon.ico", 16));
        // Сначала те, что не мельче плитки, из них самый маленький; потом остальные по убыванию.
        links.sort((a, b) -> {
            boolean x = a.size >= SIDE, y = b.size >= SIDE;
            if (x != y) return x ? -1 : 1;
            return x ? Integer.compare(a.size, b.size) : Integer.compare(b.size, a.size);
        });
        Bitmap best = null;
        int tries = 0;
        for (Link link : links) {
            try {
                URL from = new URL(at[0], link.url);
                if (!tried.add(from.toString())) continue;
                if (tries++ == 8) break;
                Bitmap icon = image(load(new URL[] {from}, MAX_IMAGE, agent, at[0].toString()));
                if (icon != null && (best == null || icon.getWidth() > best.getWidth())) best = icon;
                if (best != null && best.getWidth() >= GOOD) break;
            } catch (IOException ignored) {
                // Следующая картинка.
            }
        }
        return best;
    }

    private static int best(List<Link> links) {
        int best = 0;
        for (Link link : links) best = Math.max(best, link.size);
        return best;
    }

    private static int size(String sizes, int unknown) {
        int best = 0;
        for (Matcher m = Pattern.compile("(\\d{1,4})[xX]\\d").matcher(sizes); m.find(); ) best = Math.max(best, Integer.parseInt(m.group(1)));
        return best == 0 ? unknown : best;
    }

    /** Скачивает и записывает в at[0] адрес, на котором остановились переходы. */
    private static byte[] load(URL[] at, int limit, String agent, String referer) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            if (!at[0].getProtocol().startsWith("http")) throw new IOException("protocol");
            HttpURLConnection c = (HttpURLConnection) at[0].openConnection();      // не закрываем: следующий файл пойдёт по нему же
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", agent);
            if (referer != null) c.setRequestProperty("Referer", referer);
            int code = c.getResponseCode();
            String next = c.getHeaderField("Location");
            if (code >= 300 && code < 400 && next != null) {
                URL to = new URL(at[0], next);
                if (at[0].getProtocol().equals("https") && !to.getProtocol().equals("https")) throw new IOException("downgrade");
                at[0] = to;
                continue;
            }
            if (code != 200) throw new IOException("HTTP " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; out.size() < limit && (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
        throw new IOException("redirects");
    }

    private static Bitmap image(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > 16_000_000L) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / SIDE);
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    /**
     * Квадрат для ярлыка. Крупный непрозрачный логотип занимает его целиком, мелкий продолжается
     * цветом своего края, прозрачный ложится на белую или тёмную плитку.
     */
    private static Bitmap card(Bitmap raw) {
        int w = raw.getWidth(), h = raw.getHeight(), solid = 0;
        double light = 0, weight = 0;
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                int c = raw.getPixel(x * (w - 1) / 23, y * (h - 1) / 23);
                double a = Color.alpha(c) / 255.0;
                light += Color.luminance(c | 0xFF000000) * a;
                weight += a;
                // По две точки на сторону: сами углы у логотипа бывают скруглены.
                boolean edge = (x == 0 || x == 23) && (y == 6 || y == 17) || (y == 0 || y == 23) && (x == 6 || x == 17);
                if (edge && a > 0.9) solid++;
            }
        }
        Bitmap card = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(card);
        boolean whole = solid == 8 && w == h && w >= SIDE / 3;
        float room = whole ? SIDE : SIDE * 0.7f, scale = room / Math.max(w, h);
        if (solid == 8) canvas.drawColor(raw.getPixel(w / 4, 0) | 0xFF000000);
        else canvas.drawColor(weight > 0 && light / weight > 0.8 ? 0xFF1C1C1C : 0xFFFFFFFF);
        // За несколько удвоений мелкая картинка растёт плавно, без квадратов.
        while (raw.getWidth() * 2 < w * scale) raw = Bitmap.createScaledBitmap(raw, raw.getWidth() * 2, raw.getHeight() * 2, true);
        float left = (SIDE - w * scale) / 2, top = (SIDE - h * scale) / 2;
        canvas.drawBitmap(raw, null, new RectF(left, top, left + w * scale, top + h * scale),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return card;
    }

    private static void save(File file, Bitmap icon) throws IOException {
        file.getParentFile().mkdirs();
        File temp = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (icon != null) icon.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        if (!temp.renameTo(file)) throw new IOException("rename");
    }

    private static String key(String host) {
        host = host.toLowerCase();
        if (host.startsWith("www.")) host = host.substring(4);
        try {
            StringBuilder hex = new StringBuilder();
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(host.getBytes("UTF-8"));
            for (int i = 0; i < 12; i++) hex.append(String.format("%02x", hash[i]));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
