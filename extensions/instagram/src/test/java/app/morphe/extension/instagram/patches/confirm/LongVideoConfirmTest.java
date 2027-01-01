package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;

import com.instagram.common.session.UserSession;

import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;

import app.morphe.extension.instagram.patches.longvideo.LongVideo;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        CapturedAccountActionTestSupport.CurrentActivity.class, CapturedAccountActionTestSupport.PlatformDialogStyle.class,
        CapturedAccountActionTestSupport.Strings.class, LongVideoConfirmTest.Viewer.class,
        LongVideoConfirmTest.Account.class, LongVideoConfirmTest.NativeActions.class, LongVideoConfirmTest.Preferences.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class LongVideoConfirmTest extends CapturedAccountActionTestSupport {
    private static Object controller;
    private static String id;
    private static UserSession owner;
    private static boolean enabled, liked, disabled, reels;
    private static String undo;
    private static int requests;
    private boolean oldHeart, oldDoubleTap, oldRepost, oldDisable;

    @Implements(value = LongVideo.class, isInAndroidSdk = false)
    public static class Viewer {
        @Implementation protected static boolean enabled() { return enabled; }
        @Implementation protected static Activity activity() { return activity; }
        @Implementation protected static UserSession session() { return owner; }
        @Implementation protected static Object current() { return controller; }
        @Implementation protected static boolean isCurrent(Object origin, String media) {
            return enabled && controller == origin && id.equals(media);
        }
    }

    @Implements(value = CapturedPostConfirm.class, isInAndroidSdk = false)
    public static class Account {
        @Implementation protected static boolean currentAccount(Object session, String account) {
            return session == active && "account".equals(account);
        }
    }

    @Implements(value = Pref.class, isInAndroidSdk = false)
    public static class Preferences {
        @Implementation protected static boolean confirmLike() { return true; }
        @Implementation protected static boolean confirmRepost() { return true; }
        @Implementation protected static Set<String> confirmDoubleTapLike() { return Set.of(reels ? "reels" : "posts"); }
        @Implementation protected static boolean disableDoubleTapReel() { return disabled; }
    }

    @Implements(value = LongVideoConfirm.class, isInAndroidSdk = false)
    public static class NativeActions {
        @Implementation protected static boolean liked(Object model) { return liked; }
        @Implementation protected static void nativeRepost(Object origin, String media) {
            if (LongVideoConfirm.allowRepost(owner, media, undo)) requests++;
        }
    }

    @Before public void viewer() {
        oldHeart = SettingsStatus.confirmReelLike;
        oldRepost = SettingsStatus.confirmReelRepost;
        oldDoubleTap = SettingsStatus.confirmDoubleTapLike;
        oldDisable = SettingsStatus.disableDoubleTapLike;
        SettingsStatus.confirmReelLike = SettingsStatus.confirmReelRepost = true;
        SettingsStatus.confirmDoubleTapLike = SettingsStatus.disableDoubleTapLike = true;
        controller = new Object();
        id = "video";
        owner = new UserSession("account");
        active = owner;
        enabled = reels = true;
        disabled = liked = false;
        undo = null;
        requests = 0;
    }

    @After public void restore() {
        SettingsStatus.confirmReelLike = oldHeart;
        SettingsStatus.confirmReelRepost = oldRepost;
        SettingsStatus.confirmDoubleTapLike = oldDoubleTap;
        SettingsStatus.disableDoubleTapLike = oldDisable;
    }

    public static final class Tap {
        final Object origin = controller;
        String media = id;
        boolean repost;
        int effects;
        Object[] gesture;

        public void invoke() {
            if (repost ? LongVideoConfirm.dispatchRepost(this, origin, media)
                    : LongVideoConfirm.allowHeart(this, origin, media)) effects++;
        }
        public void invoke(Object point) { doubleTap(new Object[] {this, point}); }
        public void invoke(Object point, Object width, Object height) { doubleTap(new Object[] {this, point, width, height}); }
        private void doubleTap(Object[] tap) {
            if (LongVideoConfirm.allowDoubleTap(tap, origin, media)) {
                gesture = tap;
                effects++;
            }
        }
    }

    @Test public void cancellationHoldsBothRepostEffectsAndApprovalRunsEachOnce() {
        Tap tap = new Tap();
        tap.repost = true;
        tap.invoke();
        cancel();
        assertEquals(0, requests);
        assertEquals(0, tap.effects);
        tap.invoke();
        Button yes = dialog().getButton(AlertDialog.BUTTON_POSITIVE);
        yes.performClick();
        yes.performClick();
        idle();
        assertEquals(1, requests);
        assertEquals(1, tap.effects);
    }

    @Test public void heartRequiresApprovalAndAStillEnabledViewer() {
        Tap tap = new Tap();
        tap.invoke();
        assertEquals(0, tap.effects);
        approve();
        assertEquals(1, tap.effects);
        tap.invoke();
        enabled = false;
        approve();
        assertEquals(1, tap.effects);
    }

    @Test public void approvalCannotBecomeAnUndoOrUnlike() {
        Tap tap = new Tap();
        tap.invoke();
        liked = true;
        approve();
        tap.repost = true;
        tap.invoke();
        undo = "native-note";
        approve();
        assertEquals(0, requests);
        assertEquals(0, tap.effects);
        tap.invoke();
        tap.repost = false;
        tap.invoke();
        assertEquals(1, requests);
        assertEquals(2, tap.effects);
    }

    @Test public void doubleTapReplaysTheOriginalPointerAndMeasuredArgumentsAfterApprovalOnly() {
        Tap tap = new Tap();
        Object point = new Object();
        tap.invoke(point);
        assertNull(tap.gesture);
        approve();
        assertArrayEquals(new Object[] {tap, point}, tap.gesture);
        tap.invoke(point, 100, 200);
        assertEquals(1, tap.effects);
        approve();
        assertArrayEquals(new Object[] {tap, point, 100, 200}, tap.gesture);
        assertEquals(2, tap.effects);
    }

    @Test public void viewerAccountAndReplayedGestureTargetMustStillMatch() {
        Tap tap = new Tap();
        tap.invoke();
        active = new UserSession("other");
        approve();
        active = owner;
        tap.invoke(new Object());
        tap.media = "changed";
        approve();
        tap.media = id;
        tap.invoke();
        id = "other";
        approve();
        id = tap.media;
        tap.invoke();
        controller = new Object();
        approve();
        assertEquals(0, tap.effects);
    }

    @Test public void disableWinsAndPartialInstallsDoNotHonorUninstalledSettings() {
        Tap tap = new Tap();
        disabled = true;
        tap.invoke(new Object());
        assertEquals(0, tap.effects);
        SettingsStatus.disableDoubleTapLike = false;
        reels = false;
        tap.invoke(new Object());
        SettingsStatus.confirmDoubleTapLike = false;
        reels = true;
        tap.invoke(new Object());
        SettingsStatus.confirmReelLike = false;
        tap.invoke();
        SettingsStatus.confirmReelRepost = false;
        tap.repost = true;
        tap.invoke();
        enabled = false;
        SettingsStatus.disableDoubleTapLike = true;
        tap.invoke(new Object());
        assertNull(dialog());
        assertEquals(5, tap.effects);
        assertEquals(1, requests);
    }
}
