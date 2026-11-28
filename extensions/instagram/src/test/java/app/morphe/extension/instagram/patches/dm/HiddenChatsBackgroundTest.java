package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class HiddenChatsBackgroundTest {
    private static void set(String name, Object value) throws Exception {
        Field field = HiddenChats.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static Object get(String name) throws Exception {
        Field field = HiddenChats.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void reveal(String mode) throws Exception {
        set("hideAgainMode", mode);
        set("modeUser", "me");
        set("hiddenMode", true);
        set("openFor", "me");
    }

    @After
    public void close() throws Exception {
        set("hiddenMode", false);
        set("openFor", null);
        set("hideAgainMode", HiddenChats.HIDE_AGAIN_BACKGROUND);
    }

    @Test
    public void onlyManuallyKeepsTheInboxRevealedButShareSheetsHideThemAfterBackground() throws Exception {
        reveal(HiddenChats.HIDE_AGAIN_MANUAL);
        HiddenChats.onAppBackground(false);

        assertEquals(true, get("hiddenMode"));
        assertFalse(HiddenChats.isOpenFor("me"));
    }

    @Test
    public void otherModesAndInboxLockHideEverythingOnBackground() throws Exception {
        reveal(HiddenChats.HIDE_AGAIN_MANUAL);
        HiddenChats.onAppBackground(true);
        assertEquals(false, get("hiddenMode"));

        reveal(HiddenChats.HIDE_AGAIN_INBOX);
        HiddenChats.onAppBackground(false);
        assertEquals(false, get("hiddenMode"));
        assertFalse(HiddenChats.isOpenFor("me"));
        assertTrue(HiddenChats.hidesOnBackground(HiddenChats.HIDE_AGAIN_BACKGROUND, false));
    }
}
