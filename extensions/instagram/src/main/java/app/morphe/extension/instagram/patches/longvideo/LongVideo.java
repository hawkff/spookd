package app.morphe.extension.instagram.patches.longvideo;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;

import com.instagram.common.session.UserSession;

import java.lang.ref.WeakReference;

import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.patches.Links;
import app.morphe.extension.instagram.patches.download.ActionButton;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.shared.Utils;

/** The active standalone viewer. A menu keeps its original controller and media ID through recomposition. */
public final class LongVideo {
    private static WeakReference<Object> viewer = new WeakReference<>(null);
    private static WeakReference<Activity> host = new WeakReference<>(null);
    private static WeakReference<Object> model = new WeakReference<>(null);

    private final Object owner;
    private final String id;

    private LongVideo(Object owner, String id) {
        this.owner = owner;
        this.id = id;
    }

    public static boolean enabled() {
        return SettingsStatus.longVideoControls && SafeHook.decide("Reading long video controls failed",
                false, () -> Pref.on(Settings.LONG_VIDEO_CONTROLS));
    }

    public static void onResume(Object fragment, Activity activity, Object viewModel) {
        viewer = new WeakReference<>(fragment);
        host = new WeakReference<>(activity);
        model = new WeakReference<>(viewModel);
    }

    public static void onPause(Object fragment) {
        if (fragment != viewer.get()) return;
        viewer.clear();
        host.clear();
        model.clear();
    }

    public static Activity activity() {
        Activity activity = host.get();
        return activity == null || activity.isFinishing() || activity.isDestroyed() ? null : activity;
    }

    public static Object current() {
        return viewer.get() != null && activity() != null ? model.get() : null;
    }

    public static Object controller() {
        Object current = current();
        return current == null ? null : controllerOf(current);
    }

    public static UserSession session() {
        Object current = current();
        return current == null ? null : sessionOf(current);
    }

    public static String mediaId() {
        Object current = current();
        return current == null ? null : mediaIdOf(current);
    }

    public static Object media(String id) {
        Object current = current();
        return current == null || id == null || id.isEmpty() ? null : mediaOf(current, id);
    }

    public static boolean isCurrent(Object controller, String id) {
        return controller != null && id != null && !id.isEmpty() && enabled()
                && SafeHook.decide("Reading long video state failed", false,
                () -> controller == controller() && id.equals(mediaId()) && session() != null);
    }

    public static boolean copyLink(Object controller, String id) {
        if (!isCurrent(controller, id) || !Pref.holdSendCopyLink()) return false;
        try {
            Object media = media(id);
            if (media == null) return false;
            MediaData post = new MediaData(media);
            if ("0".equals(post.getPostID())) return false;
            InstaUtils.setClipboard(Links.processSharedUrl(Links.generatePostLink(post, 0)));
            Utils.showToastShort(str("spookd_post_link_copied"));
            return true;
        } catch (Exception | LinkageError e) {
            SafeHook.logFailureType("Could not copy the long video link", e);
            return false;
        }
    }

    public static void openActions(Object controller, String id) {
        if (!isCurrent(controller, id)) return;
        try {
            Object media = media(id);
            if (media != null) {
                ActionButton.showLongVideo(activity(), session(), media, new LongVideo(controller, id));
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            SafeHook.logFailureType("Could not read the long video", e);
        }
        Utils.showToastShort(str("spookd_action_menu_failed"));
    }

    public boolean matches(Activity activity, UserSession session) {
        return activity == activity() && session == session() && isCurrent(owner, id);
    }

    public Runnable pauseForMenu() {
        return LongVideoPlayback.pauseForMenu(owner, id);
    }

    public void showControls(Activity activity) {
        LongVideoPlayback.show(activity, owner, id);
    }

    // The patch resolves these from the viewer's own model, never a background Reel.
    static Object controllerOf(Object model) { return null; }
    static UserSession sessionOf(Object model) { return null; }
    static String mediaIdOf(Object model) { return null; }
    static Object mediaOf(Object model, String id) { return null; }
}
