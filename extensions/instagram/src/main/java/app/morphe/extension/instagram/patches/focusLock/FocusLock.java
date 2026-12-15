/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.focusLock;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import java.util.Date;

import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Commitment mode: once locked, the selected distraction-free protections are forced on
 * and cannot be turned off until the lock expires. Unlocking early requires a cooling-off
 * period, so the decision to bring Reels back cannot be made on impulse.
 */
@SuppressWarnings("unused")
public class FocusLock {
    public static final long COOLING_OFF_MS = 24L * 60 * 60 * 1000;
    /** Prefix for the per target "lock this" preferences. */
    public static final String SELECTION_PREFIX = "focus_lock_sel_";

    /**
     * Layout of the stored lock.
     *
     * A lock records what it holds and how long for. When that layout changes, an existing lock
     * no longer means what it says, so it is retired rather than enforced against values it was
     * never written for. Bump this whenever the stored shape changes.
     */
    private static final String FORMAT = "2";

    // Read on every lockable setting check, so the stored end is parsed again only after it changes.
    private static final Pref.Cached<Long> LOCKED_UNTIL =
            new Pref.Cached<>(() -> parseLong(Pref.focusLockUntil()), Settings.FOCUS_LOCK_UNTIL.key);

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception ignored) {
            return 0L;
        }
    }

    public static long lockedUntil() {
        return LOCKED_UNTIL.get();
    }

    public static long unlockRequestedAt() {
        return parseLong(Pref.focusLockUnlockRequestedAt());
    }

    // Intentionally does not consult SettingsStatus: the lock timestamp is only ever written by
    // this class, and hooks like HideNavigationButtonsPatch may read preferences at class-load time.
    public static boolean isLocked() {
        return System.currentTimeMillis() < lockedUntil();
    }

    /**
     * Whether the running lock was written before this layout existed.
     *
     * Such a lock is still honoured, through the keys it was written with. Releasing it on update
     * would turn updating spookd into a way out of a lock, which is the one thing the feature is
     * supposed to prevent. It is read rather than rewritten, so nothing is persisted behind the
     * user's back; the next lock they set is written in the current layout.
     */
    private static boolean isLegacyLock() {
        return !FORMAT.equals(Pref.focusLockFormat());
    }

    /**
     * Whether the lock is actually holding something.
     *
     * A lock with nothing selected enforces nothing, so it must not gate the settings UI or
     * block resetting either, otherwise it just locks the user out for no reason. This is what
     * everything outside of enforcement should ask.
     */
    public static boolean isActive() {
        return isLocked() && hasSelection();
    }

    /** True while an unlock request is pending its cooling-off period. */
    public static boolean isUnlockPending() {
        return isActive() && unlockRequestedAt() > 0;
    }

    /** Waiting longer than the lock itself would be pointless, so it is capped at the end. */
    public static long unlockAvailableAt() {
        return Math.min(unlockRequestedAt() + COOLING_OFF_MS, lockedUntil());
    }

    public static boolean canUnlockNow() {
        return isUnlockPending() && System.currentTimeMillis() >= unlockAvailableAt();
    }

    // Enforcement. These are OR-ed in where the setting is read, so the underlying switch keeps
    // its stored value and simply cannot take effect while the lock is on.

    /** Whether the lock currently forces {@code setting} on. */
    public static boolean isForced(BooleanSetting setting) {
        return isForced(setting.key);
    }

    public static boolean isForced(String key) {
        if (!isLocked()) return false;
        return isLegacyLock() ? legacySelected(key) : Pref.focusLockSelected(key);
    }

    /** The first released version held exactly these two things. */
    private static boolean legacySelected(String key) {
        if (FocusLockTargets.REELS_TAB_KEY.equals(key)) return Pref.legacyFocusLockBlockReels();
        if (Settings.DISABLE_EXPLORE.key.equals(key)) return Pref.legacyFocusLockBlockExplore();
        return false;
    }

    /** The Reels navigation tab, which is not a switch of its own. */
    public static boolean blocksReels() {
        return isForced(FocusLockTargets.REELS_TAB_KEY);
    }

    /** True when at least one target is picked, so there is something to lock. */
    public static boolean hasSelection() {
        if (isLegacyLock() && isLocked()) {
            return Pref.legacyFocusLockBlockReels() || Pref.legacyFocusLockBlockExplore();
        }
        for (FocusLockTargets.Target target : FocusLockTargets.available()) {
            if (Pref.focusLockSelected(target.key)) return true;
        }
        return false;
    }

    public static boolean lock() {
        long until = System.currentTimeMillis() + FocusLockDuration.millis();
        return saveLockForRestart(until);
    }

    private static String previousValue(SharedPreferences prefs, String key) {
        try {
            return prefs.getString(key, null);
        } catch (ClassCastException ignored) {
            // A backup can contain a numeric timestamp instead of a string.
            return null;
        }
    }

    private static boolean saveLockForRestart(long until) {
        Context context = Utils.getContext();
        if (context == null) return false;
        try {
            SharedPreferences prefs = context.getSharedPreferences(Constants.SPOOKD_SETTINGS, Context.MODE_PRIVATE);
            String end = Settings.FOCUS_LOCK_UNTIL.key;
            String request = Settings.FOCUS_LOCK_UNLOCK_REQUESTED_AT.key;
            String format = Settings.FOCUS_LOCK_FORMAT.key;
            SharedPreferences.Editor previous = prefs.edit()
                    .putString(end, previousValue(prefs, end))
                    .putString(request, previousValue(prefs, request));
            SharedPreferences.Editor update = prefs.edit()
                    .putString(end, String.valueOf(until))
                    .putString(request, "0");
            if (until != 0) {
                previous.putString(format, previousValue(prefs, format));
                update.putString(format, FORMAT);
            }

            // The dialog restarts immediately. A failed commit can still change the in-memory lock.
            boolean saved = false;
            try {
                saved = update.commit();
                return saved;
            } finally {
                if (!saved) previous.apply();
            }
        } catch (RuntimeException e) {
            Logger.printException(() -> "Could not save Focus Lock", e);
            return false;
        }
    }

    public static boolean requestUnlock() {
        return Pref.setFocusLockUnlockRequestedAt(String.valueOf(System.currentTimeMillis()));
    }

    public static boolean cancelUnlockRequest() {
        return Pref.setFocusLockUnlockRequestedAt("0");
    }

    public static boolean unlock() {
        return canUnlockNow() && saveLockForRestart(0L);
    }

    public static String formatDate(long millis) {
        return DateFormat.format("yyyy-MM-dd HH:mm", new Date(millis)).toString();
    }

    /** Summary shown under the lock/unlock button. */
    public static String statusSummary() {
        if (!isActive()) {
            return str("spookd_focus_lock_status_unlocked");
        }
        String until = formatDate(lockedUntil());
        if (canUnlockNow()) {
            return str("spookd_focus_lock_status_unlock_ready");
        }
        if (isUnlockPending()) {
            return String.format(str("spookd_focus_lock_status_unlock_pending"), formatDate(unlockAvailableAt()), until);
        }
        return String.format(str("spookd_focus_lock_status_locked"), until);
    }

    public static String buttonTitle() {
        if (!isActive()) return str("spookd_focus_lock_button_lock");
        if (canUnlockNow()) return str("spookd_focus_lock_button_unlock");
        if (isUnlockPending()) return str("spookd_focus_lock_button_cancel_unlock");
        return str("spookd_focus_lock_button_request_unlock");
    }
}
