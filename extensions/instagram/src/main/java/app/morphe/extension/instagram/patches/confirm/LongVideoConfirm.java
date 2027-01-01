package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;

import java.util.Arrays;

import app.morphe.extension.instagram.patches.longvideo.LongVideo;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** Hold the Compose callback, including its animation, until the same action is approved. */
public final class LongVideoConfirm {
    private enum Action { HEART, DOUBLE_TAP, REPOST }

    // Both scopes are synchronous on the viewer's UI thread, never held while the dialog is open.
    private static LongVideoConfirm replay;
    private static LongVideoConfirm repost;
    private final Action action;
    private final Object callback;
    private final Object controller;
    private final String id;
    private boolean allowed;
    private Object session;
    private String account;
    private Activity activity;

    private LongVideoConfirm(Action action, Object callback, Object controller, String id) {
        this.action = action;
        this.callback = callback;
        this.controller = controller;
        this.id = id;
    }

    // Installed from the viewer's native heart state reader and repost delegate.
    public static boolean liked(Object model) { throw new IllegalStateException(); }
    public static void nativeRepost(Object controller, String id) { throw new IllegalStateException(); }

    public static boolean allowHeart(Object callback, Object controller, String id) {
        return new LongVideoConfirm(Action.HEART, callback, controller, id).allowLike(null);
    }

    public static boolean allowDoubleTap(Object[] tap, Object controller, String id) {
        return new LongVideoConfirm(Action.DOUBLE_TAP, tap[0], controller, id).allowLike(tap);
    }

    /** GBq resolves undo from the live note, not the remembered Compose tint. Hold the caller's UI too. */
    public static boolean dispatchRepost(Object callback, Object controller, String id) {
        LongVideoConfirm previous = repost;
        LongVideoConfirm click = new LongVideoConfirm(Action.REPOST, callback, controller, id);
        boolean check = replay != null || (LongVideo.enabled()
                && SafeHook.decide("Reading repost confirmation failed", true, click::asks));
        repost = check ? click : null;
        try {
            nativeRepost(controller, id);
            return !check || click.allowed;
        } finally {
            repost = previous;
        }
    }

    public static boolean allowRepost(Object session, String id, String undoId) {
        LongVideoConfirm click = repost;
        if (click == null) return true;
        click.allowed = SafeHook.decide("Long video repost confirmation failed", false, () ->
                id.equals(click.id) && session == LongVideo.session() && click.allow(null, undoId != null));
        return click.allowed;
    }

    private boolean disabled() {
        return action == Action.DOUBLE_TAP && SettingsStatus.disableDoubleTapLike && Pref.disableDoubleTapReel();
    }

    private boolean asks() {
        switch (action) {
            case HEART: return SettingsStatus.confirmReelLike && Pref.confirmLike();
            case REPOST: return SettingsStatus.confirmReelRepost && Pref.confirmRepost();
            default: return SettingsStatus.confirmDoubleTapLike && Pref.confirmDoubleTapLike().contains(ActionConfirm.REELS);
        }
    }

    private boolean allowLike(Object[] tap) {
        return SafeHook.decide("Long video like confirmation failed", false, () -> {
            if (replay == null) {
                if (!LongVideo.enabled()) return true;
                if (disabled()) return false;
                if (!asks()) return true;
            }
            return LongVideo.isCurrent(controller, id) && allow(tap, liked(LongVideo.current()));
        });
    }

    private boolean allow(Object[] tap, boolean selected) {
        try {
            LongVideoConfirm approved = replay;
            if (approved != null) {
                if (approved.allowed || selected || approved.callback != callback || approved.action != action
                        || approved.controller != controller || !approved.id.equals(id) || !approved.current()) return false;
                approved.allowed = true;
                return true;
            }
            activity = LongVideo.activity();
            session = LongVideo.session();
            account = CapturedPostConfirm.accountId(session);
            if (current()) {
                if (selected) return true;
                String kind = action == Action.REPOST ? ActionConfirm.REPOST : ActionConfirm.LIKE;
                String target = str("spookd_confirm_captured_post", account, id);
                CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(
                        this::current, () -> resume(tap));
                if (ActionConfirm.askCapturedPost(kind, str("spookd_confirm_" + kind + "_title"), target, pending)) {
                    return false;
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Long video confirmation unavailable", t);
        }
        CapturedAccountAction.notDone();
        return false;
    }

    private boolean current() {
        try {
            return activity != null && activity == Utils.getActivity() && activity == LongVideo.activity()
                    && LongVideo.isCurrent(controller, id) && session == LongVideo.session()
                    && CapturedPostConfirm.currentAccount(session, account) && !disabled() && asks();
        } catch (ReflectiveOperationException e) {
            Logger.printException(() -> "Long video account unavailable", e);
            return false;
        }
    }

    private void resume(Object[] tap) {
        replay = this;
        try {
            Object[] args = tap == null ? new Object[0] : Arrays.copyOfRange(tap, 1, tap.length);
            CapturedPostConfirm.invokeUnchecked(callback.getClass(), "invoke", callback, args);
            if (!allowed) throw new IllegalStateException("Long video action changed");
        } finally {
            replay = null;
        }
    }
}
