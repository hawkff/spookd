package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class ActionConfirmDmActionsTest {
    public static final class ReactionRequester {
        Object[] binding = {new Object(), new Object(), "thread:one", new Object()};

        public Object[] spookdDmReactionBinding(String messageId) {
            return binding;
        }
    }

    private static Object[] reaction(Object requester, String emoji) {
        return new Object[]{requester, null, "message", "other id", emoji, "none", "picker", "client", "sheet", "entry"};
    }

    private static boolean tryReaction(ReactionRequester requester, List<Object> asked, Object[] refs, boolean remove) {
        List<Boolean> verdict = new ArrayList<>();
        boolean done = ActionConfirm.runConfirmed(requester, asked, () -> verdict.add(
                ActionConfirm.allowDmReaction(refs, remove, true, Object.class, "unused")));
        assertEquals(Collections.singletonList(done), verdict);
        return done;
    }

    @Test
    public void allowDmReactionRechecksTheMessageEmojiAndNativeBindingBeforeReplay() {
        ReactionRequester requester = new ReactionRequester();
        Object[] refs = reaction(requester, "\u2764");
        List<Object> asked = ActionConfirm.dmReactionState(refs, false, true, requester.binding);
        assertTrue(tryReaction(requester, asked, refs, false));
        assertFalse(tryReaction(requester, asked, reaction(requester, "\uD83D\uDE02"), false));
        assertFalse(tryReaction(requester, asked, refs, true));
        Object[] otherMessage = refs.clone();
        otherMessage[2] = "other message";
        assertFalse(tryReaction(requester, asked, otherMessage, false));

        Object[] binding = requester.binding;
        requester.binding = new Object[]{binding[0], binding[1], new String("thread:one"), binding[3]};
        assertTrue(tryReaction(requester, asked, refs, false));
        requester.binding = new Object[]{binding[0], binding[1], "thread:two", binding[3]};
        assertFalse(tryReaction(requester, asked, refs, false));
        requester.binding = new Object[]{binding[0], new Object(), binding[2], binding[3]};
        assertFalse(tryReaction(requester, asked, refs, false));
        requester.binding = new Object[]{new Object(), binding[1], binding[2], binding[3]};
        assertFalse(tryReaction(requester, asked, refs, false));
        requester.binding = new Object[]{binding[0], binding[1], binding[2], new Object()};
        assertFalse(tryReaction(requester, asked, refs, false));
        requester.binding = null;
        assertFalse(tryReaction(requester, asked, refs, false));
    }

    @Test
    public void defaultHeartGetsADialogLabelButKeepsItsNativeNullEmojiAndAllEightStrings() {
        Object[] refs = reaction(new Object(), null);
        assertEquals("\u2764", ActionConfirm.dmReactionEmoji(refs));
        assertArrayEquals(new Object[]{null, "message", "other id", null, "none", "picker", "client", "sheet", "entry",
                false, true}, ActionConfirm.dmReactionArguments(refs, false, true));
    }

    @Test
    public void removeAndNoGoGoStraightToStockWithoutReadingTheBinding() {
        Object[] refs = reaction(new Object(), "\u2764");
        assertTrue(ActionConfirm.allowDmReaction(refs, true, true, Object.class, "unused"));
        assertTrue(ActionConfirm.allowDmReaction(refs, false, false, Object.class, "unused"));
    }

    @Test
    public void dmReactionOnceDoesNotSendOnCancelOrRunARepeatedApproval() {
        List<String> sent = new ArrayList<>();
        ActionConfirm.dmReactionOnce(() -> sent.add("cancelled"));
        Runnable approved = ActionConfirm.dmReactionOnce(() -> sent.add("approved"));
        assertTrue(sent.isEmpty());
        approved.run();
        approved.run();
        assertEquals(Collections.singletonList("approved"), sent);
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
