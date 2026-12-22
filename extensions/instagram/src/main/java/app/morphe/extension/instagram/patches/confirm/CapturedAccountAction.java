/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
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
        Activity host = ActionConfirm.activityOf(anchor == null ? null : anchor.getContext());
        if (host == null || host.isFinishing() || target == null || target.isEmpty()) {
            notDone();
            return;
        }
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
            Runnable closed = () -> {
                live[0] = false;
                open = false;
            };
            open = true;
            try {
                ActionConfirm.showUntilPaused(host, dialog, closed);
            } catch (RuntimeException e) {
                closed.run();
                throw e;
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Account confirmation unavailable", t);
            notDone();
        }
    }
}
