package app.morphe.extension.instagram.patches.longvideo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import app.morphe.extension.instagram.patches.download.ActionButton;
import app.morphe.extension.instagram.utils.IgStr;
import kotlin.Unit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        LongVideoActionsTest.Viewer.class, LongVideoActionsTest.Button.class, LongVideoActionsTest.Strings.class})
public class LongVideoActionsTest {
    @Implements(value = LongVideo.class, isInAndroidSdk = false)
    public static class Viewer {
        static boolean enabled;
        static Object controller;
        static String id;
        static int opens;

        @Implementation protected static boolean enabled() { return enabled; }
        @Implementation protected static boolean isCurrent(Object target, String mediaId) {
            return enabled && controller == target && mediaId.equals(id);
        }
        @Implementation protected static void openActions(Object target, String mediaId) {
            assertSame(controller, target);
            assertEquals(id, mediaId);
            opens++;
        }
    }

    @Implements(value = ActionButton.class, isInAndroidSdk = false)
    public static class Button {
        static int icon;
        @Implementation protected static int iconResource(Context context) { return icon; }
        @Implementation protected static String description() { return "Action button"; }
    }

    @Implements(value = IgStr.class, isInAndroidSdk = false)
    public static class Strings {
        @Implementation protected static String str(String key) { return key; }
    }

    @Test public void coldRenderBindsBothClicksToTheRenderedVideo() {
        Context context = RuntimeEnvironment.getApplication();
        Object controller = new Object();
        Viewer.enabled = true;
        Button.icon = 42;
        LongVideoActions button = LongVideoActions.create(context, controller, "first", false);
        LongVideoActions more = LongVideoActions.create(context, controller, "first", true);
        assertEquals(42, button.icon);
        assertEquals(42, more.icon);
        assertEquals("Action button", button.label);
        assertEquals("spookd_long_video_actions", more.label);
        assertSame(Unit.INSTANCE, button.invoke());
        assertEquals(0, Viewer.opens);

        Viewer.controller = controller;
        Viewer.id = "first";
        button.invoke();
        more.onClick(null);
        assertEquals(2, Viewer.opens);

        Viewer.id = "next";
        button.invoke();
        more.onClick(null);
        Viewer.id = "first";
        Viewer.controller = new Object();
        button.invoke();
        more.onClick(null);
        Viewer.controller = controller;
        Viewer.enabled = false;
        button.invoke();
        more.onClick(null);
        assertEquals(2, Viewer.opens);
    }

    @Test public void disabledOrIncompleteRowsDoNotCreateActions() {
        Context context = RuntimeEnvironment.getApplication();
        Object controller = new Object();
        Viewer.enabled = false;
        Button.icon = 42;
        assertNull(LongVideoActions.create(context, controller, "first", false));
        assertNull(LongVideoActions.create(context, controller, "first", true));
        Viewer.enabled = true;
        assertNull(LongVideoActions.create(context, controller, "", false));
        assertNull(LongVideoActions.create(context, null, "first", true));
        Button.icon = 0;
        assertNull(LongVideoActions.create(context, controller, "first", false));
    }
}
