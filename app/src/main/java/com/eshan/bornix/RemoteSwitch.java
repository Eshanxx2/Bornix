package com.eshan.bornix;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Remote switch (kill switch): the owner can disable installed copies by
 * setting "enabled": false in switch.json in the GitHub repo.
 *
 * Privacy: this is the ONLY network request Bornix makes. It downloads a
 * tiny public JSON file; nothing the user types is ever sent anywhere.
 *
 * Behaviour: checks run on a background thread, throttled to once per
 * 10 minutes per process (unless forced). The last known state is cached
 * in SharedPreferences. If the fetch fails (offline), the cached state is
 * used; with no cache the app fails open (keyboard keeps working).
 */
public final class RemoteSwitch {
    private static final String SWITCH_URL =
            "https://raw.githubusercontent.com/Eshanxx2/Bornix/main/switch.json";
    private static final long THROTTLE_MS = 10L * 60L * 1000L;
    private static volatile long lastCheckMs = 0L;
    private static volatile boolean checking = false;

    public interface Callback {
        void onResult(boolean enabled, String message);
    }

    private RemoteSwitch() {}

    /** Last known state; defaults to enabled (fail open). */
    public static boolean isEnabledCached(Context c) {
        try {
            return Prefs.get(c).getBoolean("remote_enabled", true);
        } catch (Throwable t) {
            return true;
        }
    }

    public static String messageCached(Context c) {
        try {
            String m = Prefs.get(c).getString("remote_message", "");
            return m == null ? "" : m;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * Check the remote switch in the background. Never blocks the caller.
     * The callback (if any) is invoked on the main thread with the fresh
     * state, or the cached state when throttled/offline.
     */
    public static void check(Context context, boolean force, Callback callback) {
        final Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        if (!force && (checking || now - lastCheckMs < THROTTLE_MS)) {
            if (callback != null) {
                boolean en = isEnabledCached(app);
                String msg = messageCached(app);
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(en, msg));
            }
            return;
        }
        checking = true;
        lastCheckMs = now;
        new Thread(() -> {
            boolean enabled = isEnabledCached(app);
            String message = messageCached(app);
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(
                        SWITCH_URL + "?t=" + System.currentTimeMillis()).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");
                StringBuilder sb = new StringBuilder();
                try (InputStream in = conn.getInputStream();
                     BufferedReader reader = new BufferedReader(
                             new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    char[] buf = new char[1024];
                    int n;
                    while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
                }
                JSONObject json = new JSONObject(sb.toString());
                enabled = json.optBoolean("enabled", true);
                message = json.optString("message", "");
                Prefs.get(app).edit()
                        .putBoolean("remote_enabled", enabled)
                        .putString("remote_message", message)
                        .putLong("remote_checked_at", System.currentTimeMillis())
                        .apply();
            } catch (Throwable ignored) {
                // Offline / fetch failed: keep cached state (fail open if none).
            }
            checking = false;
            if (callback != null) {
                final boolean en = enabled;
                final String msg = message;
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(en, msg));
            }
        }).start();
    }
}
