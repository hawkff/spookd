package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class ActionConfirmMessageFailureTest {
    @Test
    public void anUnreadableComposerLetsTheMessageGoThrough() {
        ActionConfirmChatSendTest.Composer composer = new ActionConfirmChatSendTest.Composer(() -> {
            throw new IllegalStateException("composer gone");
        });
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(composer, Arrays.asList("hi", false), () -> {
            seen.add(ActionConfirm.allowMessageSend(composer, false, "input", "text", "unused"));
            seen.add(ActionConfirm.allowMessageSend(composer, false, "missing", "text", "unused"));
            seen.add(ActionConfirm.allowMessageSend(composer, false, "input", "missing", "unused"));
        });

        assertEquals(Arrays.asList(true, true, true), seen);
        assertFalse(ActionConfirm.isReplaying());
        assertTrue(done);
    }
}
