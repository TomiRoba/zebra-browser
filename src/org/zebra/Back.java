package org.zebra;

import java.util.Locale;

/**
 * «Назад» в Chromium перескакивает страницы, на которых не заметил касания: это защита от сайтов-ловушек.
 * Под неё попадала и страница поиска, и человек оказывался на главном экране. Поиск не перескакиваем.
 */
public final class Back {
    private Back() {}

    /** Страница с результатами поиска: в адресе есть раздел search и сам запрос. */
    public static boolean search(String address) {
        if (address == null || !address.startsWith("http")) return false;
        int mark = address.indexOf('?');
        if (mark < 0) return false;
        int slashes = address.indexOf("//");
        int slash = address.indexOf('/', slashes + 2);
        if (slash < 0 || slash > mark) return false;
        String host = address.substring(slashes + 2, slash).toLowerCase(Locale.ROOT);
        String path = address.substring(slash, mark).toLowerCase(Locale.ROOT) + "/";
        boolean section = path.contains("/search/") || (path.equals("/") && host.endsWith("duckduckgo.com"))
                || (path.equals("/s/") && host.endsWith("baidu.com"));
        if (!section) return false;
        for (String pair : address.substring(mark + 1).split("[&#]")) {
            int is = pair.indexOf('=');
            if (is <= 0 || is == pair.length() - 1) continue;
            switch (pair.substring(0, is)) {
                case "q": case "text": case "p": case "query": case "wd": case "s": case "search": return true;
                default:
            }
        }
        return false;
    }
}
