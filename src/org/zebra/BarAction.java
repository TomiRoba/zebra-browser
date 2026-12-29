package org.zebra;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.RecognizerResultsIntent;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;

/** Невидимое окно: выполняет нажатие в строке поиска и сразу закрывается. */
public final class BarAction extends Activity {
    private static final int SPEECH = 1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;                      // уже ждём ответ голосового ввода
        String action = getIntent().getAction();
        if (action == null) action = "open";
        try {
            switch (action) {
                case Bar.VOICE:
                    startActivityForResult(new Intent(this, VoiceInput.class), SPEECH);
                    return;
                case Bar.PHOTO:
                    // Официальная ссылка Google на Lens. Сам экран камеры посторонним открывать нельзя:
                    // приложение Google от этого падает.
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://search.google/ways-to-search/lens/try"))
                            .setPackage("com.google.android.googlequicksearchbox").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    break;
                case Bar.INCOGNITO:
                    shortcut("chromium.shortcut.action.OPEN_NEW_INCOGNITO_TAB");
                    break;
                case Bar.TAB:
                    shortcut("chromium.shortcut.action.OPEN_NEW_TAB");
                    break;
                case "search":
                    search();
                    break;
                case "open":
                    startActivity(getPackageManager().getLaunchIntentForPackage(getPackageName()));
                    break;
                default:
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(action)).setPackage(getPackageName())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (ActivityNotFoundException e) {
            if (!action.equals(Bar.PHOTO)) throw e;
            Toast.makeText(this, R.string.bar_no_photo, Toast.LENGTH_LONG).show();
        }
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == SPEECH && result == RESULT_OK && data != null) {
            ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (heard != null && !heard.isEmpty()) results(heard.get(0));
        }
        finish();
    }

    /** Открывает ввод запроса. */
    private void search() {
        startActivity(new Intent(Intent.ACTION_WEB_SEARCH)
                .setClassName(this, "org.chromium.chrome.browser.searchwidget.SearchActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Сразу показывает результаты поисковика, выбранного в браузере. */
    private void results(String text) {
        startActivity(new Intent(RecognizerResultsIntent.ACTION_VOICE_SEARCH_RESULTS)
                .setClassName(this, "com.google.android.apps.chrome.IntentDispatcher")
                .putStringArrayListExtra(RecognizerResultsIntent.EXTRA_VOICE_SEARCH_RESULT_STRINGS,
                        new ArrayList<>(Collections.singletonList(text)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void shortcut(String action) {
        startActivity(new Intent(action).setClassName(this, "org.chromium.chrome.browser.LauncherShortcutActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
