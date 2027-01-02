package org.zebra;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;

/**
 * Приложения просят показать ссылку в мини-окне (Custom Tab): строка сверху, крестик, нет панели «Зебры».
 * Без этих просьб в намерении та же ссылка открывается обычной вкладкой.
 */
public final class Links {
    static final String NAME = "links";

    private Links() {}

    public static Intent plain(Context context, Intent intent) {
        try {
            if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || !page(intent.getData())
                    || !Boot.on(context, NAME)) return intent;
            Bundle extras = intent.getExtras();
            if (extras == null) return intent;
            ArrayList<String> asked = new ArrayList<>();
            for (String key : extras.keySet()) {
                // Приложения-сайты, вход в аккаунт и разовые окна без своего вида не работают.
                if (key.endsWith("LAUNCH_AUTH_TAB") || key.endsWith("LAUNCH_AS_TRUSTED_WEB_ACTIVITY")
                        || key.endsWith("ENABLE_EPHEMERAL_BROWSING") || key.endsWith("EXTRA_OPEN_NEW_INCOGNITO_TAB")) return intent;
                if (key.startsWith("android.support.customtabs.") || key.startsWith("androidx.browser.")) asked.add(key);
            }
            if (asked.isEmpty()) return intent;
            Intent plain = new Intent(intent);
            for (String key : asked) plain.removeExtra(key);
            return plain;
        } catch (RuntimeException broken) {
            return intent;              // чужие данные внутри не прочитались: пусть решает сам браузер
        }
    }

    /** Обычная страница, а не вход в аккаунт: после входа мини-окно само возвращает в приложение. */
    private static boolean page(Uri uri) {
        if (uri == null || !uri.isHierarchical()) return false;
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return false;
        String host = String.valueOf(uri.getHost()), path = String.valueOf(uri.getPath()).toLowerCase();
        return uri.getQueryParameter("redirect_uri") == null && uri.getQueryParameter("client_id") == null
                && !host.equals("accounts.google.com") && !path.contains("oauth");
    }
}
