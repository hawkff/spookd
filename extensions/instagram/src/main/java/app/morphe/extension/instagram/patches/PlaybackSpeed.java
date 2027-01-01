/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.WeakHashMap;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

public final class PlaybackSpeed {
    static final float[] PRESETS = {0.5f, 1f, 1.25f, 1.5f, 1.75f, 2f};
    static final int SKIP_MS = 10_000;
    // Instagram's player clamps speeds to this range.
    private static final float MIN_SPEED = 0.25f;
    private static final float MAX_SPEED = 4f;

    private static volatile WeakReference<Object> startedReel = new WeakReference<>(null);
    private static volatile WeakReference<Object> startedFeed = new WeakReference<>(null);
    // Both native restore paths and both kinds of picks use the Reel's Media, not its playback wrapper.
    private static final WeakHashMap<Object, Boolean> menuPicks = new WeakHashMap<>();
    private static final WeakHashMap<Object, Float> panelPicks = new WeakHashMap<>();

    // A holder, so the pure helpers below load without the settings classes.
    private static final class DefaultSpeed {
        static final Pref.Cached<Float> VALUE = new Pref.Cached<>(
                () -> parseSpeed(Pref.value(Settings.DEFAULT_PLAYBACK_SPEED)),
                Settings.DEFAULT_PLAYBACK_SPEED.key);
    }

    private PlaybackSpeed() {}

    /** Called when a Reels or feed video is prepared. 1 leaves Instagram's speed alone. */
    public static float defaultSpeed() {
        try {
            return DefaultSpeed.VALUE.get();
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to read the default playback speed", t);
            return 1f;
        }
    }

    /** Called when a Reels player starts playing. */
    public static void onReelStarted(Object player) {
        if (startedReel.get() != player) startedReel = new WeakReference<>(player);
        ReelsPlayerOptions.onReelStarted(player);
    }

    public static void onFeedStarted(Object player) {
        if (startedFeed.get() != player) startedFeed = new WeakReference<>(player);
    }

    /** The native request behind Expand. A dialog pause already owned by the Reels menu stays with it. */
    public static final class ExpandedVideo {
        private final Object player, request;
        private final boolean reel, resume;
        public final int startMs;

        private ExpandedVideo(Object player, Object request, boolean reel) {
            this.player = player;
            this.request = request;
            this.reel = reel;
            startMs = Math.max(0, positionMs(player));
            resume = isPlaying(player);
            if (resume) setPlaying(player, false);
        }

        public void finish(int position) {
            try {
                if ((reel ? startedReel : startedFeed).get() != player || reelPlaybackSource(player) != request) return;
                try {
                    if (position >= 0) {
                        int duration = durationMs(player);
                        // Return to the last playable instant so Instagram handles looping or stopping.
                        if (duration > 0) seekTo(player, seekTarget(position, 0, duration), false);
                    }
                } finally {
                    if (resume && reelPlaybackSource(player) == request && !isPlaying(player)) setPlaying(player, true);
                }
            } catch (RuntimeException | LinkageError e) {
                Logger.printException(() -> "Could not return to the expanded video", e);
            }
        }
    }

    public static ExpandedVideo expandVideo(boolean reel, Object media) {
        try {
            Object player = (reel ? startedReel : startedFeed).get();
            Object request = player == null ? null : reelPlaybackSource(player);
            if (request == null || media == null || (reel && ReelsPlayerOptions.isEndedReel(request))) return null;
            Object playing = reel ? itemMedia(playingContent(player)) : feedMedia(request);
            return media.equals(playing) ? new ExpandedVideo(player, request, reel) : null;
        } catch (RuntimeException | LinkageError e) {
            Logger.printException(() -> "Could not read the video for Expand", e);
            return null;
        }
    }

    static boolean isLastStarted(Object player) {
        return player != null && startedReel.get() == player;
    }

    /** Called on the main thread when a speed is picked in Instagram's Reels menu. */
    public static void onMenuSpeedPicked(Object media, float speed) {
        if (media == null) return;
        try {
            Object player = startedReel.get();
            Object currentMedia = player == null ? null : reelMedia(player);
            boolean current = currentMedia != null && matchesPlayingMedia(player, currentMedia, media);
            boolean replacedPanelPick = rememberMenuPick(current ? currentMedia : media);
            // A same-speed menu pick can short-circuit while the actual player runs at Spookd's speed.
            if (current && (replacedPanelPick || (speed == 1f && defaultSpeed() != 1f))) setSpeed(player, speed);
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to note a Reels menu speed", t);
        }
    }

    static synchronized boolean rememberMenuPick(Object media) {
        menuPicks.put(media, Boolean.TRUE);
        return panelPicks.remove(media) != null;
    }

    /** Called on the main thread when the panel sets a speed. */
    static void onPanelSpeedPicked(Object player, float speed) {
        rememberPanelPick(reelMedia(player), speed);
    }

    static synchronized void rememberPanelPick(Object media, float speed) {
        if (media != null) panelPicks.put(media, speed);
    }

    /** Zero keeps the current player's native rate. */
    public static float reelPreparedSpeed(Object media) {
        try {
            return resolvePreparedSpeed(media, defaultSpeed());
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to resolve a newly prepared Reel's speed", t);
            return 0f;
        }
    }

    static synchronized float resolvePreparedSpeed(Object media, float defaultSpeed) {
        Float panelSpeed = panelPicks.get(media);
        if (panelSpeed != null) return panelSpeed;
        return defaultSpeed == 1f || menuPicks.containsKey(media) ? 0f : defaultSpeed;
    }

    /** Called with the speed Instagram restores for a pending or currently loaded Reel. */
    public static Float reelResumeSpeed(Float nativeSpeed, Object item) {
        if (nativeSpeed == null) return null;
        try {
            return resolveMediaSpeed(nativeSpeed, itemMedia(item), defaultSpeed());
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to resolve the Reel speed", t);
            return nativeSpeed;
        }
    }

    static synchronized Float resolveMediaSpeed(Float nativeSpeed, Object media, float defaultSpeed) {
        return resolveReelSpeed(nativeSpeed, panelPicks.get(media), menuPicks.containsKey(media), defaultSpeed);
    }

    // The default replaces only Instagram's 1x for a Reel without a pick; other restored speeds are left alone.
    static Float resolveReelSpeed(Float nativeSpeed, Float panelSpeed, boolean menuPick, float defaultSpeed) {
        if (nativeSpeed == null) return null;
        if (panelSpeed != null) return panelSpeed;
        if (menuPick || nativeSpeed != 1f) return nativeSpeed;
        return defaultSpeed;
    }

    /** Opens the panel for the reel whose menu row was tapped. Runs on the main thread. */
    public static void openPanel(Context context, Object media) {
        try {
            Object player = startedReel.get();
            Object source = player == null ? null : reelPlaybackSource(player);
            if (source == null || media == null || !matchesPlayingMedia(player, reelMedia(player), media)) {
                Utils.showToastShort(str("spookd_speed_panel_no_video"));
                return;
            }
            PlaybackSpeedPanel.showForReel(context, player, source);
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to open the speed panel", t);
        }
    }

    private static boolean matchesPlayingMedia(Object player, Object currentMedia, Object media) {
        if (media.equals(currentMedia)) return true;
        try {
            // Carousel playback can wrap the selected child instead of the controller's parent Reel.
            return media.equals(itemMedia(playingContent(player)));
        } catch (ClassCastException ignored) {
            return false;
        }
    }

    static boolean isCurrentReelSource(Object player, Object source) {
        return source != null && startedReel.get() == player && reelPlaybackSource(player) == source;
    }

    // The bodies below are replaced at patch time with calls into Instagram's video player.
    private static Object reelPlaybackSource(Object player) {
        return null;
    }

    static Object playingContent(Object player) {
        return null;
    }

    private static Object reelMedia(Object player) {
        return null;
    }

    private static Object itemMedia(Object item) {
        return null;
    }

    private static Object feedMedia(Object request) {
        return null;
    }

    private static boolean isPlaying(Object player) {
        return false;
    }

    private static void setPlaying(Object player, boolean playing) {
    }

    static int positionMs(Object player) {
        return 0;
    }

    static int durationMs(Object player) {
        return 0;
    }

    // Instagram's own seek flags; false for both is a plain seek.
    static void seekTo(Object player, int positionMs, boolean flag) {
    }

    static void setSpeed(Object player, float speed) {
    }

    static float parseSpeed(String value) {
        try {
            float speed = Float.parseFloat(value);
            return speed >= MIN_SPEED && speed <= MAX_SPEED ? speed : 1f;
        } catch (RuntimeException e) {
            return 1f;
        }
    }

    static String speedLabel(float speed) {
        return (speed == (int) speed ? Integer.toString((int) speed) : Float.toString(speed)) + "x";
    }

    static String formatTime(int ms) {
        int seconds = Math.max(ms, 0) / 1000;
        int hours = seconds / 3600;
        return hours > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    // Stops one millisecond short of the end so a skip forward does not count as finishing the video.
    static int seekTarget(int positionMs, int deltaMs, int durationMs) {
        return Math.max(0, Math.min(positionMs + deltaMs, durationMs - 1));
    }
}
