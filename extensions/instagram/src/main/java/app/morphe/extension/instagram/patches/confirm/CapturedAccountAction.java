/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.function.BooleanSupplier;

import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** A question about a fixed account and target, independent of subsequent control bindings. */
public final class CapturedAccountAction {
    private static boolean open;

    private CapturedAccountAction() {}

    // Filled by the installer with the native current-session reader.
    public static Object currentSession() { return null; }
    public static String accountId(Object session) { return null; }

    static void notDone() { Utils.showToastShort(str("spookd_confirm_not_done")); }

    static void ask(View anchor, String action, Object session, String target,
                    BooleanSupplier current, Runnable send) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> ask(anchor, action, session, target, current, send));
            return;
        }
        if (open) return;
        Activity activity = Utils.getActivity();
        if (anchor != null) {
            android.content.Context context = anchor.getContext();
            while (context instanceof android.content.ContextWrapper && !(context instanceof Activity)) {
                context = ((android.content.ContextWrapper) context).getBaseContext();
            }
            if (context instanceof Activity) activity = (Activity) context;
        }
        if (activity == null || activity.isFinishing() || target == null || target.isEmpty()) {
            notDone();
            return;
        }
        final Activity host = activity;
        boolean[] live = {true};
        try {
            if (currentSession() != session || !current.getAsBoolean()) {
                notDone();
                return;
            }
            AlertDialog dialog = new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(host))
                    .setTitle(str("spookd_confirm_" + action + "_title"))
                    .setMessage(str("spookd_confirm_account_target", accountId(session), target))
                    .setNegativeButton(str("spookd_cancel"), null)
                    .setPositiveButton(str("spookd_confirm_" + action + "_action"), (shown, which) -> {
                        if (!live[0] || !((AlertDialog) shown).isShowing()) return;
                        live[0] = false;
                        try {
                            if (currentSession() != session || !current.getAsBoolean()) {
                                notDone();
                                return;
                            }
                            send.run();
                        } catch (Throwable t) {
                            Logger.printException(() -> "Confirmed account action failed", t);
                            notDone();
                        }
                    }).create();
            Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityPaused(Activity paused) { if (paused == host) dialog.dismiss(); }
                @Override public void onActivityCreated(Activity a, Bundle b) {}
                @Override public void onActivityStarted(Activity a) {}
                @Override public void onActivityResumed(Activity a) {}
                @Override public void onActivityStopped(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                @Override public void onActivityDestroyed(Activity a) {}
            };
            host.getApplication().registerActivityLifecycleCallbacks(lifecycle);
            dialog.setOnDismissListener(shown -> {
                live[0] = false;
                open = false;
                host.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            });
            open = true;
            try {
                dialog.show();
            } catch (RuntimeException e) {
                open = false;
                live[0] = false;
                host.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
                throw e;
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Account confirmation unavailable", t);
            notDone();
        }
    }
}
