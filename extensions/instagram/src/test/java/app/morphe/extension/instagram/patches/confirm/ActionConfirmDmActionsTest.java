package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class ActionConfirmDmActionsTest {
    private static Object[] reaction(Object handler, String emoji) {
        return new Object[]{handler, null, "message", "other id", emoji, "none", null, null, null};
    }

    @Test
    public void anApprovedReactionReplaysOnlyWithTheSameEmojiAndMessage() {
        Object handler = new Object();
        List<Object> asked = Arrays.asList("message", "other id", "\u2764", false);
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(handler, asked, () -> seen.add(
                ActionConfirm.allowDmReaction(reaction(handler, "\u2764"), false, true, Object.class, "unused")));
        boolean dropped = ActionConfirm.runConfirmed(handler, asked, () -> seen.add(
                ActionConfirm.allowDmReaction(reaction(handler, "\uD83D\uDE02"), false, true, Object.class, "unused")));

        assertEquals(Arrays.asList(true, false), seen);
        assertTrue(done);
        assertFalse(dropped);
    }

    @Test
    public void anApprovedVoiceMessageReplaysForThatRecordingOnly() {
        Object recording = new Object();
        List<Boolean> seen = new ArrayList<>();

        ActionConfirm.runConfirmed(recording, Collections.emptyList(), () -> seen.add(
                ActionConfirm.allowVoiceSend(new Object(), recording, Object.class, "unused")));

        assertEquals(Collections.singletonList(true), seen);
    }
}
