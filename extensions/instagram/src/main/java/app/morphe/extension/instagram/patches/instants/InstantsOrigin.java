/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.instants;

import android.app.Activity;

import app.morphe.extension.instagram.patches.dm.ActivityCallbacks;
import app.morphe.extension.shared.Utils;

/**
 * The screen an Instant send started on, watched until its question is shown, so a send whose screen
 * was left meanwhile is dropped instead of going out unasked.
 */
final class InstantsOrigin extends ActivityCallbacks {
    private final Activity activity;
    private volatile boolean paused;

    private InstantsOrigin(Activity activity) {
        this.activity = activity;
    }

    /** Any thread: the screen shown now, watched for a pause. */
    static InstantsOrigin current() {
        InstantsOrigin origin = new InstantsOrigin(Utils.getActivity());
        if (origin.activity != null) origin.activity.getApplication().registerActivityLifecycleCallbacks(origin);
        return origin;
    }

    /** Main thread, once: stops watching; true when the screen is gone, paused or no longer shown. */
    // A camera to viewer switch inside the same activity still shows the question there, so nothing goes out unasked.
    boolean left() {
        if (activity == null) return true;
        activity.getApplication().unregisterActivityLifecycleCallbacks(this);
        return wasLeft(activity.isFinishing() || activity.isDestroyed(), paused, activity == Utils.getActivity());
    }

    static boolean wasLeft(boolean finishing, boolean paused, boolean stillShown) {
        return finishing || paused || !stillShown;
    }

    @Override
    public void onActivityPaused(Activity pausedActivity) {
        if (pausedActivity == activity) paused = true;
    }
}
