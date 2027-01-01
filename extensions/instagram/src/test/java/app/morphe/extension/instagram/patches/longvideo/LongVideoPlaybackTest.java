package app.morphe.extension.instagram.patches.longvideo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import com.instagram.common.session.UserSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.instagram.patches.ReelSeekPanelTest;
import app.morphe.extension.instagram.utils.IgStr;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {LongVideoPlaybackTest.Viewer.class,
        LongVideoPlaybackTest.Native.class, LongVideoPlaybackTest.Strings.class, ReelSeekPanelTest.PlatformStyle.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class LongVideoPlaybackTest {
    private static final String ID = "123_456";
    private static final Object controller = new Object();
    private static final Object model = new Object();
    private static UserSession session;
    private static ActivityController<Activity> host;
    private static Object player;
    private static String media, playingId;
    private static boolean playing, requested, muted;
    private static int toggles, position, scrubFrom;
    private static float speed;

    @Implements(value = LongVideo.class, isInAndroidSdk = false)
    public static class Viewer {
        @Implementation protected static Object current() { return model; }
        @Implementation protected static Activity activity() { return host.get(); }
        @Implementation protected static UserSession session() { return session; }
        @Implementation protected static boolean isCurrent(Object owner, String id) {
            return owner == controller && id.equals(media);
        }
    }

    @Implements(value = IgStr.class, isInAndroidSdk = false)
    public static class Strings {
        @Implementation protected static String str(String key) { return key; }
    }

    @Implements(value = LongVideoPlayback.class, isInAndroidSdk = false)
    public static class Native {
        @Implementation protected static Object fullPlayer(Object viewer, Object account) {
            return viewer == model && account == session ? player : null;
        }
        @Implementation protected static String playerId(Object target) { return playingId; }
        @Implementation protected static boolean isPlaying(Object target) { return playing; }
        @Implementation protected static boolean requested(Object viewer) { return requested; }
        @Implementation protected static boolean isMuted(Object viewer) { return muted; }
        @Implementation protected static float currentSpeed(Object viewer) { return speed; }
        @Implementation protected static int position(Object target) { return position; }
        @Implementation protected static int duration(Object target) { return 60_000; }
        @Implementation protected static void togglePlayback(Object owner) {
            assertSame(controller, owner);
            requested = !requested;
            toggles++;
        }
        @Implementation protected static void toggleSound(Object owner) { muted = !muted; }
        @Implementation protected static void changeSpeed(Object owner, float value) { speed = value; }
        @Implementation protected static void seek(Object target, int value) {
            assertSame(player, target);
            position = value;
        }
        @Implementation protected static void onScrubbed(Object owner, int from, int to) {
            assertSame(controller, owner);
            assertEquals(position, to);
            scrubFrom = from;
        }
    }

    @Before public void setup() {
        host = Robolectric.buildActivity(Activity.class).setup();
        session = new UserSession();
        player = new Object();
        media = ID;
        playingId = "123";
        playing = requested = true;
        muted = false;
        toggles = 0;
        speed = 1.25f;
        position = 12_000;
        scrubFrom = -1;
    }

    @After public void close() {
        host.pause().stop().destroy();
    }

    @Test public void menuOwnsOnlyItsPauseAndResumesOnceEvenBeforeDecoderCatchesUp() {
        playing = false;
        LongVideoPlayback.pauseForMenu(controller, ID).run();
        playing = true;
        requested = false;
        LongVideoPlayback.pauseForMenu(controller, ID).run();
        assertEquals(0, toggles);
        requested = true;
        Runnable resume = LongVideoPlayback.pauseForMenu(controller, ID);
        assertFalse(requested);
        resume.run();
        assertTrue(requested);
        requested = false;
        resume.run();
        assertEquals(2, toggles);
    }

    @Test public void menuRejectsAnotherMediaOwnerOrReboundPlayerAndNeverPausesAnAlreadyResumedVideo() {
        playingId = "123_999";
        LongVideoPlayback.pauseForMenu(controller, ID).run();
        playingId = "1234";
        LongVideoPlayback.pauseForMenu(controller, ID).run();
        assertEquals(0, toggles);
        playingId = ID;
        Runnable resume = LongVideoPlayback.pauseForMenu(controller, ID);
        player = new Object();
        resume.run();
        assertFalse(requested);
        requested = true;
        resume = LongVideoPlayback.pauseForMenu(controller, ID);
        requested = true;
        resume.run();
        assertEquals(2, toggles);
    }

    @Test public void switchingAccountsWhilePausedDoesNotResume() {
        Runnable resume = LongVideoPlayback.pauseForMenu(controller, ID);
        session = new UserSession();
        resume.run();
        assertFalse(requested);
    }

    @Test public void panelUsesNativeStateAndRejectsAnOldDragAndTapsAfterMediaChanges() {
        LongVideoPlayback.show(host.get(), controller, ID);
        shadowOf(Looper.getMainLooper()).idle();
        Dialog dialog = ShadowDialog.getLatestDialog();
        ViewGroup content = dialog.findViewById(android.R.id.content);
        ViewGroup panel = (ViewGroup) content.getChildAt(0);
        SeekBar bar = (SeekBar) ((ViewGroup) panel.getChildAt(1)).getChildAt(1);
        ViewGroup skip = (ViewGroup) panel.getChildAt(2);
        ViewGroup rates = (ViewGroup) panel.getChildAt(3);
        ViewGroup controls = (ViewGroup) panel.getChildAt(4);
        assertEquals(12_000, bar.getProgress());
        assertEquals(60_000, bar.getMax());
        assertEquals(1.25f, speed, 0f);
        assertEquals(0, toggles);
        assertFalse(muted);
        skip.getChildAt(1).performClick();
        assertEquals(12_000, scrubFrom);
        assertEquals(22_000, position);
        rates.getChildAt(5).performClick();
        TextView play = (TextView) controls.getChildAt(0);
        TextView mute = (TextView) controls.getChildAt(1);
        assertEquals("spookd_video_editor_pause", play.getText().toString());
        assertEquals("spookd_long_video_mute", mute.getText().toString());
        play.performClick();
        mute.performClick();
        assertEquals("spookd_video_editor_play", play.getText().toString());
        assertEquals("spookd_long_video_unmute", mute.getText().toString());
        assertFalse(requested);
        assertTrue(muted);
        assertEquals(2f, speed, 0f);

        SeekBar.OnSeekBarChangeListener drag = ReflectionHelpers.getField(bar, "mOnSeekBarChangeListener");
        drag.onProgressChanged(bar, 60_000, true);
        assertEquals(59_999, position);
        drag.onStartTrackingTouch(bar);
        bar.setProgress(50_000);
        media = "789_456";
        drag.onStopTrackingTouch(bar);
        assertFalse(dialog.isShowing());
        media = ID;
        skip.getChildAt(0).performClick();
        rates.getChildAt(0).performClick();
        play.performClick();
        mute.performClick();
        assertEquals(59_999, position);
        assertEquals(2f, speed, 0f);
        assertTrue(muted);
        assertFalse(requested);
    }
}
