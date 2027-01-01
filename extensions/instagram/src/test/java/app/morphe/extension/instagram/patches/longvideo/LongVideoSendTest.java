package app.morphe.extension.instagram.patches.longvideo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import app.morphe.extension.instagram.utils.Pref;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {LongVideoSendTest.Viewer.class, LongVideoSendTest.Switch.class})
public class LongVideoSendTest {
    private static boolean viewerEnabled, holdEnabled;
    private static Object current;
    private static String mediaId;
    private static int attempts, copies;
    private int shares;
    private final Function0<Unit> tap = () -> {
        shares++;
        return Unit.INSTANCE;
    };

    @Implements(value = Pref.class, isInAndroidSdk = false)
    public static class Switch {
        @Implementation protected static boolean holdSendCopyLink() { return holdEnabled; }
    }

    @Implements(value = LongVideo.class, isInAndroidSdk = false)
    public static class Viewer {
        @Implementation protected static boolean enabled() { return viewerEnabled; }
        @Implementation protected static boolean copyLink(Object controller, String id) {
            attempts++;
            if (controller != current || !mediaId.equals(id)) return false;
            copies++;
            return true;
        }
    }

    @Before public void setup() {
        viewerEnabled = holdEnabled = true;
        current = new Object();
        mediaId = "123_456";
        attempts = copies = 0;
    }

    @Test public void eitherSwitchOffLeavesTheOriginalCallbackUntouched() {
        viewerEnabled = false;
        assertSame(tap, LongVideoSend.bind(current, mediaId, tap));
        viewerEnabled = true;
        holdEnabled = false;
        assertSame(tap, LongVideoSend.bind(current, mediaId, tap));
    }

    @Test public void tapSharesAndHoldOnlyCopies() {
        LongVideoSend send = (LongVideoSend) LongVideoSend.bind(current, mediaId, tap);
        assertSame(Unit.INSTANCE, send.invoke());
        assertEquals(1, shares);
        assertEquals(0, attempts);
        assertSame(Unit.INSTANCE, send.hold.invoke());
        assertEquals(1, copies);
        assertEquals(1, shares);
    }

    @Test public void staleControllerOrMediaNeverSharesOrCopiesTheReplacement() {
        LongVideoSend send = (LongVideoSend) LongVideoSend.bind(current, mediaId, tap);
        mediaId = "789_456";
        send.hold.invoke();
        mediaId = "123_456";
        current = new Object();
        send.hold.invoke();
        assertEquals(2, attempts);
        assertEquals(0, copies);
        assertEquals(0, shares);
    }

    @Test public void disablingEitherSwitchAfterBindingConsumesTheHoldWithoutAction() {
        LongVideoSend send = (LongVideoSend) LongVideoSend.bind(current, mediaId, tap);
        holdEnabled = false;
        send.hold.invoke();
        holdEnabled = true;
        viewerEnabled = false;
        send.hold.invoke();
        assertEquals(0, attempts);
        assertEquals(0, shares);
    }
}
