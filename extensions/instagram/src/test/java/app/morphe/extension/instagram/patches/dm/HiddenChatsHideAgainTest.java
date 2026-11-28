package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class HiddenChatsHideAgainTest {
    @Test
    public void onlyManualModeWithoutInboxLockKeepsHiddenChatsOpenInTheBackground() {
        assertTrue(HiddenChats.hidesOnBackground(HiddenChats.HIDE_AGAIN_BACKGROUND, false));
        assertTrue(HiddenChats.hidesOnBackground(HiddenChats.HIDE_AGAIN_INBOX, false));
        assertFalse(HiddenChats.hidesOnBackground(HiddenChats.HIDE_AGAIN_MANUAL, false));
        assertTrue(HiddenChats.hidesOnBackground(HiddenChats.HIDE_AGAIN_MANUAL, true));
    }
}
