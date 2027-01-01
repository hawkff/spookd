package app.morphe.extension.instagram.patches.longvideo;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import com.instagram.common.session.UserSession;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE, shadows = LongVideoTest.Bridge.class)
public class LongVideoTest {
    @Implements(value = LongVideo.class, isInAndroidSdk = false)
    public static class Bridge {
        @Implementation protected static boolean enabled() { return true; }
        @Implementation protected static Object controllerOf(Object model) { return model; }
        @Implementation protected static String mediaIdOf(Object model) { return "video"; }
        @Implementation protected static UserSession sessionOf(Object model) { return (UserSession) model; }
    }

    private final Object fragment = new Object();

    @After public void close() {
        LongVideo.onPause(fragment);
    }

    @Test public void capturesOnlyTheResumedViewerAndRejectsLateCallbacks() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Object old = new Object();
        UserSession first = new UserSession("one");
        UserSession second = new UserSession("two");
        LongVideo.onResume(old, activity, first);
        assertTrue(LongVideo.isCurrent(first, "video"));
        assertFalse(LongVideo.isCurrent(first, "other"));
        LongVideo.onResume(fragment, activity, second);
        LongVideo.onPause(old);
        assertSame(second, LongVideo.current());
        assertFalse(LongVideo.isCurrent(first, "video"));
        assertTrue(LongVideo.isCurrent(second, "video"));
        LongVideo.onPause(fragment);
        assertNull(LongVideo.activity());
        assertFalse(LongVideo.isCurrent(second, "video"));
    }

    @Test public void missingSessionAndFinishingActivityCannotHandleActions() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        UserSession session = new UserSession("one");
        LongVideo.onResume(fragment, activity, null);
        assertFalse(LongVideo.isCurrent(session, "video"));
        LongVideo.onResume(fragment, activity, session);
        activity.finish();
        assertNull(LongVideo.current());
        assertFalse(LongVideo.isCurrent(session, "video"));
    }
}
