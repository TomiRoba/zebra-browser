package org.zebra;

import android.app.Activity;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.View;
import android.view.ViewGroup;
import java.util.WeakHashMap;

/** Замок на закладках: список виден только после отпечатка пальца (или кода экрана, если палец не подошёл). */
final class Lock implements Application.ActivityLifecycleCallbacks {
    static final String NAME = "bookmarks_lock";
    private static final String BOOKMARKS = "org.chromium.chrome.browser.app.bookmarks.BookmarkActivity";

    private static final class State {
        View cover;
        boolean asking;
    }

    private static boolean started;
    private final WeakHashMap<Activity, State> states = new WeakHashMap<>();

    static void start(Context context) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        if (started || !(app instanceof Application)) return;
        started = true;
        ((Application) app).registerActivityLifecycleCallbacks(new Lock());
    }

    /** Без кода или отпечатка в самом телефоне проверять нечем, и замок не действует. */
    static boolean possible(Context context) {
        return context.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    static void ask(Activity activity, int title, Runnable yes, Runnable no) {
        BiometricPrompt.Builder prompt = new BiometricPrompt.Builder(activity).setTitle(activity.getString(title))
                .setConfirmationRequired(false);
        if (Build.VERSION.SDK_INT >= 30) {
            prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            prompt.setDeviceCredentialAllowed(true);
        }
        prompt.build().authenticate(new CancellationSignal(), activity.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        yes.run();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence text) {
                        no.run();
                    }
                });
    }

    private static boolean guards(Activity activity) {
        return BOOKMARKS.equals(activity.getClass().getName()) && Boot.on(activity, NAME) && possible(activity);
    }

    private void cover(Activity activity) {
        State state = states.computeIfAbsent(activity, a -> new State());
        if (state.cover != null) return;
        state.cover = new View(activity);
        state.cover.setBackgroundColor(Color.BLACK);
        state.cover.setClickable(true);
        state.cover.setElevation(1000);
        ((ViewGroup) activity.getWindow().getDecorView()).addView(state.cover, new ViewGroup.LayoutParams(-1, -1));
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle saved) {
        if (!guards(activity)) return;
        cover(activity);
        // В списке недавних приложений закладок тоже не видно.
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(false);
    }

    @Override
    public void onActivityResumed(Activity activity) {
        State state = states.get(activity);
        if (state == null || state.cover == null || state.asking) return;
        state.asking = true;
        state.cover.bringToFront();
        ask(activity, R.string.lock_open, () -> {
            state.asking = false;
            ((ViewGroup) activity.getWindow().getDecorView()).removeView(state.cover);
            state.cover = null;
        }, () -> {
            state.asking = false;
            activity.finish();
        });
    }

    /** Ушли из закладок в другое приложение: при возвращении спросим снова. */
    @Override
    public void onActivityStopped(Activity activity) {
        if (states.containsKey(activity) && !activity.isFinishing()) cover(activity);
    }

    @Override
    public void onActivityStarted(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {
        states.remove(activity);
    }
}
