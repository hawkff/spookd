package app.morphe.extension.instagram.patches;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {ReelSeekPanelTest.NativePlayer.class, ReelSeekPanelTest.PlatformStyle.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class ReelSeekPanelTest {
    private static class Player {
        Object request = new Object(), media = new Object();
        int duration, reads, seeks, lastSeek, speedWrites;
        boolean playing;
        Runnable onSpeed = () -> {};
    }

    // Only the native accessors populated by the bytecode patch are replaced.
    @Implements(value = PlaybackSpeed.class, isInAndroidSdk = false)
    public static class NativePlayer {
        @Implementation protected static Object reelPlaybackSource(Object p) { return ((Player) p).request; }
        @Implementation protected static Object reelMedia(Object p) { return ((Player) p).media; }
        @Implementation protected static Object playingContent(Object p) { return ((Player) p).media; }
        @Implementation protected static Object itemMedia(Object item) { return item; }
        @Implementation protected static Object feedMedia(Object request) { return request; }
        @Implementation protected static boolean isPlaying(Object p) { return ((Player) p).playing; }
        @Implementation protected static void setPlaying(Object p, boolean playing) { ((Player) p).playing = playing; }
        @Implementation protected static int durationMs(Object p) { Player player = (Player) p; player.reads++; return player.duration; }
        @Implementation protected static int positionMs(Object p) { return 1000; }
        @Implementation protected static void seekTo(Object p, int ms, boolean flag) {
            Player player = (Player) p;
            player.seeks++;
            player.lastSeek = ms;
        }
        @Implementation protected static void setSpeed(Object p, float speed) { Player player = (Player) p; player.speedWrites++; player.onSpeed.run(); }
    }

    @Implements(value = InstagramPreferenceStyle.class, isInAndroidSdk = false)
    public static class PlatformStyle {
        @Implementation protected static Context dialogContext(Context c) { return new ContextThemeWrapper(c, android.R.style.Theme_DeviceDefault_Light); }
        @Implementation protected static int primaryTextColor() { return 0xff000000; }
        @Implementation protected static int selectionColor() { return 0xff000000; }
        @Implementation protected static int backgroundColor() { return 0xffffffff; }
    }

    private final Player player = new Player();
    private ActivityController<Activity> activity;
    private Dialog dialog;
    private SeekBar bar;
    private View forward, doubleSpeed;
    private Class<?> utils;
    private Object savedContext;
    private boolean contextChanged;

    @Before public void setup() throws Exception {
        activity = Robolectric.buildActivity(Activity.class).setup();
        utils = Class.forName("app.morphe.extension.shared.Utils");
        savedContext = ReflectionHelpers.getStaticField(utils, "context");
        ReflectionHelpers.setStaticField(utils, "context", RuntimeEnvironment.getApplication());
        contextChanged = true;
    }

    @After public void close() {
        try {
            try {
                if (dialog != null) dialog.dismiss();
            } finally {
                if (activity != null) activity.pause().stop().destroy();
            }
        } finally {
            if (contextChanged) ReflectionHelpers.setStaticField(utils, "context", savedContext);
        }
    }

    private void open() {
        PlaybackSpeed.onReelStarted(player);
        PlaybackSpeed.openPanel(activity.get(), player.media);
        dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        ViewGroup content = dialog.findViewById(android.R.id.content);
        ViewGroup panel = (ViewGroup) content.getChildAt(0);
        bar = (SeekBar) ((ViewGroup) panel.getChildAt(1)).getChildAt(1);
        forward = ((ViewGroup) panel.getChildAt(2)).getChildAt(1);
        doubleSpeed = ((ViewGroup) panel.getChildAt(3)).getChildAt(5);
        advance(50);
    }

    private static void advance(int millis) { shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS); }

    @Test public void expandOnlyPausesTheMatchingFeedItemAndReturnsItsPosition() {
        player.duration = 90_000;
        player.playing = true;
        PlaybackSpeed.onFeedStarted(player);
        assertNull(PlaybackSpeed.expandVideo(false, new Object()));
        assertTrue(player.playing);
        PlaybackSpeed.ExpandedVideo video = PlaybackSpeed.expandVideo(false, player.request);
        assertEquals(1000, video.startMs);
        assertFalse(player.playing);
        video.finish(71_000);
        assertEquals(71_000, player.lastSeek);
        assertTrue(player.playing);
    }

    @Test public void expandLeavesAnExistingReelPauseToTheMenuOrUser() {
        player.duration = 60_000;
        PlaybackSpeed.onReelStarted(player);
        PlaybackSpeed.expandVideo(true, player.media).finish(15_000);
        assertEquals(15_000, player.lastSeek);
        assertFalse(player.playing);
    }

    @Test public void completedExpandReturnsToTheLastPlayableInstantWithoutTakingOverTheMenuPause() {
        player.duration = 60_000;
        PlaybackSpeed.onReelStarted(player);
        PlaybackSpeed.expandVideo(true, player.media).finish(60_000);
        assertEquals(59_999, player.lastSeek);
        assertFalse(player.playing);

        player.playing = true;
        PlaybackSpeed.expandVideo(true, player.media).finish(60_025);
        assertEquals(2, player.seeks);
        assertEquals(59_999, player.lastSeek);
        assertTrue(player.playing);
    }

    @Test public void closingBeforePlaybackResumesWithoutSeekingButNeverTouchesAReboundRequest() {
        player.duration = 60_000;
        player.playing = true;
        PlaybackSpeed.onReelStarted(player);
        PlaybackSpeed.expandVideo(true, player.media).finish(-1);
        assertTrue(player.playing);
        assertEquals(0, player.seeks);
        PlaybackSpeed.ExpandedVideo video = PlaybackSpeed.expandVideo(true, player.media);
        player.request = new Object();
        video.finish(15_000);
        assertFalse(player.playing);
        assertEquals(0, player.seeks);
    }

    @Test public void metadataArrivesAfterOpening() {
        player.duration = -1;
        open();
        assertFalse(bar.isEnabled());
        player.duration = 60_000;
        advance(500);
        assertTrue(bar.isEnabled());
        assertEquals(60_000, bar.getMax());
        assertEquals(1000, bar.getProgress());
        dialog.dismiss();
        advance(6000);
        assertEquals(2, player.reads);
    }

    @Test public void pendingMetadataStopsAfterTenRetries() {
        open();
        advance(20_000);
        assertEquals(11, player.reads);
        assertFalse(bar.isEnabled());
    }

    @Test public void sameRequestAcceptsDragAndForwardPositions() {
        player.duration = 60_000;
        open();
        SeekBar.OnSeekBarChangeListener drag = ReflectionHelpers.getField(bar, "mOnSeekBarChangeListener");
        drag.onStartTrackingTouch(bar);
        bar.setProgress(25_000);
        drag.onStopTrackingTouch(bar);
        assertEquals(1, player.seeks);
        assertEquals(25_000, player.lastSeek);
        forward.performClick();
        assertEquals(2, player.seeks);
        assertEquals(11_000, player.lastSeek);
    }

    @Test public void sameMediaOnNewRequestRejectsTheEndOfADrag() {
        player.duration = 60_000;
        open();
        SeekBar.OnSeekBarChangeListener drag = ReflectionHelpers.getField(bar, "mOnSeekBarChangeListener");
        drag.onStartTrackingTouch(bar);
        player.request = new Object();
        drag.onStopTrackingTouch(bar);
        forward.performClick();
        doubleSpeed.performClick();
        advance(6000);
        assertEquals(0, player.seeks);
        assertEquals(0, player.speedWrites);
        assertEquals(1, player.reads);
    }

    @Test public void rebindDuringSpeedChangeDoesNotRecordAPickForTheNextReel() {
        player.duration = 60_000;
        open();
        player.onSpeed = () -> { player.request = new Object(); player.media = new Object(); };
        doubleSpeed.performClick();
        assertEquals(1, player.speedWrites);
        Map<?, ?> picks = ReflectionHelpers.getStaticField(PlaybackSpeed.class, "panelPicks");
        assertFalse(picks.containsKey(player.media));
    }
}
