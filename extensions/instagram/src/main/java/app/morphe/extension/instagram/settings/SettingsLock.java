/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.patches.dm.InboxLock;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Lock spookd settings: settings screens open once the device's biometric or screen lock confirms
 * it, then freely until the app goes to the background, which closes them and locks again. Reads
 * the stored switch, like Inbox lock, so it holds while features are off. Main thread only.
 */
public final class SettingsLock {
    // Package-private so tests can start from a fresh process state and stand in the switch.
    static boolean installed;
    static boolean unlocked;
    static Predicate<Context> stored = SettingsLock::storedSwitch;
    // Started activities seen since watching began; one stopped before that is simply not in it.
    static final Set<Activity> started = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Activity> screens = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Activity> resumed = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Activity> hiddenFromRecents = Collections.newSetFromMap(new WeakHashMap<>());

    private SettingsLock() {
    }

    /** Whether the lock applies: the switch is on and a secure screen lock exists, so it never locks the user out. */
    static boolean enabled(Context context) {
        return stored.test(context) && InboxLock.canConfirmCredential(context);
    }

    /** The switch as its row stored it: the settings file, read through the screen's own context. */
    static boolean storedSwitch(Context context) {
        SharedPreferences file = context.getSharedPreferences(Constants.SHARED_PREF_NAME, Context.MODE_PRIVATE);
        boolean value = file.getBoolean(Settings.SETTINGS_LOCK.key, false);
        Logger.printInfo(() -> "Settings lock: stored " + value + ", shared " + SharedPref.getBooleanPref(Settings.SETTINGS_LOCK)
                + ", in file " + file.getAll().containsKey(Settings.SETTINGS_LOCK.key));
        return value;
    }

    /** From the settings switch: false, with a toast, when there is no secure screen lock to ask for. */
    public static boolean allowTurningOn(Context context) {
        boolean allowed = InboxLock.canConfirmCredential(context);
        Logger.printInfo(() -> "Settings lock: turning on " + (allowed ? "allowed" : "refused, no secure lock"));
        if (!allowed) {
            Utils.showToastShort(str("spookd_settings_lock_no_lock"));
            return false;
        }
        // Turned on from inside settings, so this session is already past the lock.
        unlocked = true;
        return true;
    }

    /** Called with the first resumed activity, so leaving the app can be told apart from then on. Never throws. */
    static void install(Activity first) {
        watch(first);
        started.add(first);
        resumed.add(first);
    }

    // Also called from each settings launch, so closing on leaving the app never depends on the startup hook.
    private static void watch(Activity activity) {
        if (installed) return;
        installed = true;
        try {
            register(activity.getApplication());
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: cannot watch the app's activities", t);
        }
    }

    private static void register(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity activity) { started.add(activity); }

            @Override
            public void onActivityStopped(Activity activity) {
                started.remove(activity);
                // A rotation stops and restarts the activity; only really leaving the app locks again.
                if (started.isEmpty() && !activity.isChangingConfigurations()) lock(activity, "app left with " + activity.getClass().getSimpleName());
            }

            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityResumed(Activity a) { resumed.add(a); }
            @Override public void onActivityPaused(Activity a) { resumed.remove(a); }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static void lock(Context context, String reason) {
        Logger.printInfo(() -> "Settings lock: lock, " + reason);
        unlocked = false;
        try {
            if (!enabled(context)) return;
            for (Activity screen : screens) screen.finish();
            screens.clear();
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: cannot close settings", t);
        }
    }

    /**
     * From the settings launch: runs {@code setup} now, or once the screen lock confirms it;
     * cancelling closes the screen. A gate that fails opens settings anyway. A setup that runs on
     * an already resumed activity is followed by {@code resumedInit}, the init its resume would run.
     */
    static void open(Activity activity, Runnable setup, Runnable resumedInit) {
        watch(activity);
        String decision = decide(activity);
        Logger.printInfo(() -> "Settings lock: " + decision);
        if (!"asked".equals(decision)) {
            show(activity, setup, resumedInit);
            return;
        }
        if (InboxLock.isPrompting()) {
            // A prompt that confirmed the device lock counts for settings too.
            InboxLock.afterPrompt(confirmed -> {
                if (confirmed) unlocked = true;
                if (!activity.isFinishing() && !activity.isDestroyed()) open(activity, setup, resumedInit);
            });
            return;
        }
        try {
            InboxLock.confirmViewerWithCredential(activity, () -> {
                unlocked = true;
                if (!activity.isFinishing() && !activity.isDestroyed()) show(activity, setup, resumedInit);
            }, "spookd_settings_lock_prompt");
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: prompt failed, opening settings", t);
            show(activity, setup, resumedInit);
        }
    }

    /** asked, unlocked, disabled, no secure lock, or unreadable, which opens settings. */
    private static String decide(Activity activity) {
        try {
            if (unlocked) return "unlocked";
            if (!stored.test(activity)) return "disabled";
            if (!InboxLock.canConfirmCredential(activity)) return "no secure lock";
            return "asked";
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: cannot read its state, opening settings", t);
            return "unreadable";
        }
    }

    /**
     * Runs {@code reset}, which deletes settings, now or once the screen lock confirms it while the
     * lock applies. Cancelling, a prompt already up or a failed prompt runs nothing.
     */
    static void confirmReset(Activity activity, Runnable reset) {
        try {
            if (unlocked || !enabled(activity)) {
                reset.run();
                return;
            }
            InboxLock.confirm(activity, () -> {
                unlocked = true;
                reset.run();
            });
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: reset prompt failed, nothing was reset", t);
        }
    }

    private static void show(Activity activity, Runnable setup, Runnable resumedInit) {
        screens.add(activity);
        hideFromRecents(activity);
        setup.run();
        if (resumed.contains(activity)) resumedInit.run();
    }

    // The recents preview is taken after the app is left, too late for closing the screens to keep it out.
    /** Main thread: whether this settings screen's recents preview is the lock's to keep hidden. */
    public static boolean owns(Activity activity) {
        return hiddenFromRecents.contains(activity);
    }

    private static void hideFromRecents(Activity activity) {
        try {
            if (!stored.test(activity)) return;
            hiddenFromRecents.add(activity);
            // Android 13 and newer keep ordinary screenshots working; older ones can only mark the window secure.
            if (Build.VERSION.SDK_INT >= 33) {
                activity.setRecentsScreenshotEnabled(false);
            } else {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Settings lock: cannot hide settings from recents", t);
        }
    }
}
