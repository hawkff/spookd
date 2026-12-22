/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;

public final class ReelsPlayerOptions {
    // A request belongs to one player and can wrap a carousel child instead of the tapped parent.
    private static EndedReel endedReel;

    private static final class EndedReel {
        final WeakReference<Object> player;
        final WeakReference<Object> request;

        EndedReel(Object player, Object request) {
            this.player = new WeakReference<>(player);
            this.request = new WeakReference<>(request);
        }
    }

    // Reels viewers opened from the home feed whose sound was already turned off once.
    private static final Set<Object> mutedFeedViewers = Collections.newSetFromMap(new WeakHashMap<>());

    // A holder, so the state helpers below load without the settings classes.
    private static final class Switches {
        static final Pref.Cached<Boolean> START_MUTED = cached(Settings.REELS_START_MUTED);
        static final Pref.Cached<Boolean> STOP_LOOPING = cached(Settings.REELS_STOP_LOOPING);
        static final Pref.Cached<Boolean> TAP_TO_PAUSE = cached(Settings.REELS_TAP_TO_PAUSE);
        static final Pref.Cached<Boolean> EXPANDED_FEED_MUTED = cached(Settings.EXPANDED_FEED_VIDEOS_MUTED);

        private static Pref.Cached<Boolean> cached(BooleanSetting setting) {
            return new Pref.Cached<>(() -> Pref.on(setting), setting.key);
        }

        static boolean isOn(Pref.Cached<Boolean> option) {
            try {
                return option.get();
            } catch (Throwable t) {
                Logger.printException(() -> "Failed to read a Reels player option", t);
                return false;
            }
        }
    }

    private ReelsPlayerOptions() {}

    /** Called on the main thread when the Reels controller would play sound. */
    public static boolean startMuted() {
        return Switches.isOn(Switches.START_MUTED);
    }

    /**
     * Called before a Reels viewer checks whether to play sound, with the viewer's source.
     * Returns whether to turn Instagram's sound off now: once per viewer opened from the home feed.
     */
    public static boolean muteExpandedFeedVideo(Object viewer, Object source) {
        try {
            return isHomeFeedSource(source) && Switches.isOn(Switches.EXPANDED_FEED_MUTED) && firstSoundCheck(viewer);
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to mute an expanded feed video", t);
            return false;
        }
    }

    // Instagram's Reels viewer sources for videos opened from the home feed are named FEED_TIMELINE*.
    static boolean isHomeFeedSource(Object source) {
        return source instanceof Enum && ((Enum<?>) source).name().startsWith("FEED_TIMELINE");
    }

    static boolean firstSoundCheck(Object viewer) {
        if (viewer == null) return false;
        synchronized (mutedFeedViewers) {
            return mutedFeedViewers.add(viewer);
        }
    }

    /** Called when a Reels player is told to play, with Instagram's loop flag set. */
    public static boolean stopLooping() {
        return Switches.isOn(Switches.STOP_LOOPING);
    }

    /** Returns whether single taps should choose the native pause action over mute. */
    public static boolean tapPausesReel() {
        return Switches.isOn(Switches.TAP_TO_PAUSE);
    }

    /** Called when the attached Reels player reaches the end of its request. */
    public static void onReelEnded(Object player, Object request) {
        if (stopLooping()) markEnded(player, request);
    }

    /** Called when a Reels player starts playing. */
    static synchronized void onReelStarted(Object player) {
        if (endedReel != null && endedReel.player.get() == player) endedReel = null;
    }

    /** Lets the caller avoid querying Instagram's active request when no Reel has ended. */
    public static synchronized boolean hasEndedReel() {
        return endedReel != null && hasEndedReel(stopLooping());
    }

    /** Whether the Reel on screen stopped at its end. The marker alone can outlive a swipe to the next Reel. */
    public static synchronized boolean currentReelEnded() {
        return hasEndedReel() && PlaybackSpeed.isLastStarted(endedReel.player.get());
    }

    public static synchronized boolean isEndedReel(Object request) {
        return request != null && hasEndedReel() && endedReel.request.get() == request;
    }

    /** Consume only the request just rewound; a replacement or cleared marker must not resume. */
    public static synchronized boolean finishEndedReelSeek(Object request, boolean seekSucceeded) {
        return seekSucceeded && endedReel != null && finishEndedReelSeek(request, true, stopLooping());
    }

    private static boolean hasEndedReel(boolean stopLooping) {
        if (endedReel != null && (!stopLooping || endedReel.player.get() == null || endedReel.request.get() == null)) {
            endedReel = null;
        }
        return endedReel != null;
    }

    static synchronized boolean finishEndedReelSeek(Object request, boolean seekSucceeded, boolean stopLooping) {
        if (!seekSucceeded || request == null || !hasEndedReel(stopLooping) || endedReel.request.get() != request) return false;
        endedReel = null;
        return true;
    }

    static synchronized void markEnded(Object player, Object request) {
        if (player != null && request != null) endedReel = new EndedReel(player, request);
    }
}
