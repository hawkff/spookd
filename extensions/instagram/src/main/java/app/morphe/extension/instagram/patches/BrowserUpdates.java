package app.morphe.extension.instagram.patches;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.ActivityCallbacks;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

/** Check when Instagram is visible. No alarms, services or background wakeups. */
public final class BrowserUpdates extends ActivityCallbacks implements Runnable {
    static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final long START_DELAY = TimeUnit.SECONDS.toMillis(10);
    private static final long RECHECK = TimeUnit.MINUTES.toMillis(15);
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Context app;
    private int started;
    private volatile boolean visible;
    private final Runnable finishStop = () -> {
        if (started == 0) stop();
    };
    private volatile int generation;
    private volatile long retryAfter;

    BrowserUpdates(Context app) {
        this.app = app;
    }

    public static void install() {
        Context context = Utils.getContext();
        if (context == null || SafeStartup.featuresOff()) return;
        Context app = context.getApplicationContext();
        if (!(app instanceof Application)) return;
        if (Build.VERSION.SDK_INT >= 28 && !app.getPackageName().equals(Application.getProcessName())) return;
        ((Application) app).registerActivityLifecycleCallbacks(new BrowserUpdates(app));
    }

    @Override public void onActivityStarted(Activity activity) {
        if (++started != 1) return;
        timer.removeCallbacks(finishStop);
        if (!visible) {
            visible = true;
            timer.postDelayed(this, START_DELAY);
        }
    }

    @Override public void onActivityStopped(Activity activity) {
        if (started == 0 || --started != 0) return;
        // A rotation stops the old activity just before its replacement starts.
        if (activity != null && activity.isChangingConfigurations()) timer.postDelayed(finishStop, 2000);
        else stop();
    }

    private void stop() {
        visible = false;
        generation++;
        timer.removeCallbacks(this);
    }

    static boolean due(long updated, long now) {
        return updated <= 0 || updated > now || now - updated >= DAY;
    }

    static boolean allowedNetwork(NetworkCapabilities network, boolean wifiOnly) {
        return network != null && network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && (!wifiOnly || network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && !network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
    }

    boolean permitted(int foreground, Network network) {
        if (generation != foreground || !visible || !SettingsStatus.browserFilter
                || !Pref.on(Settings.BROWSER_FILTER) || !Pref.on(Settings.BROWSER_AUTO_UPDATE)) return false;
        ConnectivityManager manager = app.getSystemService(ConnectivityManager.class);
        // Inspect only the active network. Never route around a VPN to reach Wi-Fi.
        return network != null && manager != null && network.equals(manager.getActiveNetwork())
                && allowedNetwork(manager.getNetworkCapabilities(network), Pref.on(Settings.BROWSER_WIFI_ONLY));
    }

    @Override public void run() {
        if (!visible) return;
        if (started == 0) {
            timer.postDelayed(this, START_DELAY);
            return;
        }
        timer.postDelayed(this, RECHECK);
        if (SystemClock.elapsedRealtime() < retryAfter) return;
        int foreground = generation;
        BrowserLists.updates.execute(() -> {
            try {
                if (foreground != generation || !visible || !Pref.on(Settings.BROWSER_FILTER)
                        || !Pref.on(Settings.BROWSER_AUTO_UPDATE)) return;
                ConnectivityManager manager = app.getSystemService(ConnectivityManager.class);
                if (manager == null) return;
                Network network = manager.getActiveNetwork();
                BooleanSupplier allowed = () -> permitted(foreground, network);
                BrowserLists.refreshDue(app, System.currentTimeMillis(), allowed,
                        (list, file, current) -> list.download(file, network, current));
            } catch (IOException | RuntimeException ignored) {
                // Keep the previous rules. A failed transfer must not repeat on every reopen.
                if (generation == foreground) retryAfter = SystemClock.elapsedRealtime() + RECHECK;
            }
        });
    }
}
