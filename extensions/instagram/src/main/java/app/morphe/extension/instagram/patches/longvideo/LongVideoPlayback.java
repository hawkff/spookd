package app.morphe.extension.instagram.patches.longvideo;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;

import app.morphe.extension.instagram.patches.PlaybackSpeedPanel;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.shared.Utils;

/** Main-thread controls bound to one full-screen long video. */
public final class LongVideoPlayback {
    private final Activity activity;
    private final Object viewer, controller, player, session;
    private final String id;
    private boolean resume;

    private LongVideoPlayback(Activity activity, Object controller, String id) {
        this.activity = activity;
        this.controller = controller;
        this.id = id;
        viewer = LongVideo.current();
        session = LongVideo.session();
        player = viewer == null || session == null ? null : fullPlayer(viewer, session);
    }

    public static void show(Activity activity, Object controller, String id) {
        try {
            LongVideoPlayback video = new LongVideoPlayback(activity, controller, id);
            if (video.isCurrent()) PlaybackSpeedPanel.showForLongVideo(activity, video);
            else Utils.showToastShort(str("spookd_speed_panel_no_video"));
        } catch (RuntimeException | LinkageError e) {
            SafeHook.logFailureType("Could not open long video controls", e);
        }
    }

    public static Runnable pauseForMenu(Object controller, String id) {
        try {
            LongVideoPlayback video = new LongVideoPlayback(LongVideo.activity(), controller, id);
            if (video.isCurrent() && video.playRequested() && isPlaying(video.player)) {
                togglePlayback(controller);
                video.resume = true;
                return video::resumeAfterMenu;
            }
        } catch (RuntimeException | LinkageError e) {
            SafeHook.logFailureType("Could not pause the long video", e);
        }
        return () -> {};
    }

    private void resumeAfterMenu() {
        if (!resume) return;
        resume = false;
        try {
            // The controller toggles the request synchronously; the decoder can still be playing.
            if (isCurrent() && !playRequested()) togglePlayback(controller);
        } catch (RuntimeException | LinkageError e) {
            SafeHook.logFailureType("Could not resume the long video", e);
        }
    }

    public boolean isCurrent() {
        return player != null && activity != null && LongVideo.isCurrent(controller, id)
                && activity == LongVideo.activity() && viewer == LongVideo.current()
                && session == LongVideo.session() && player == fullPlayer(viewer, session)
                && sameMedia(id, playerId(player));
    }

    // The player can have just the media PK while the viewer has PK_owner, or vice versa.
    private static boolean sameMedia(String id, String playing) {
        if (id == null || id.isEmpty() || playing == null || playing.isEmpty()) return false;
        return id.equals(playing) || (id.indexOf('_') < 0 && playing.startsWith(id + "_"))
                || (playing.indexOf('_') < 0 && id.startsWith(playing + "_"));
    }

    public int positionMs() { return position(player); }
    public int durationMs() { return duration(player); }
    public boolean playRequested() { return requested(viewer); }
    public boolean muted() { return isMuted(viewer); }
    public float speed() { return currentSpeed(viewer); }

    public void togglePlay() { togglePlayback(controller); }
    public void toggleMute() { toggleSound(controller); }
    public void setSpeed(float speed) { changeSpeed(controller, speed); }

    public void seekTo(int target) {
        int from = positionMs();
        seek(player, target);
        if (isCurrent()) onScrubbed(controller, from, target);
    }

    // Replaced with Instagram's full-player binding, state and callbacks at patch time.
    private static Object fullPlayer(Object viewer, Object session) { return null; }
    private static String playerId(Object player) { return null; }
    private static boolean isPlaying(Object player) { return false; }
    private static int position(Object player) { return 0; }
    private static int duration(Object player) { return 0; }
    private static boolean requested(Object viewer) { return false; }
    private static boolean isMuted(Object viewer) { return false; }
    private static float currentSpeed(Object viewer) { return 1f; }
    private static void togglePlayback(Object controller) {}
    private static void toggleSound(Object controller) {}
    private static void changeSpeed(Object controller, float speed) {}
    private static void seek(Object player, int target) {}
    private static void onScrubbed(Object controller, int from, int to) {}
}
