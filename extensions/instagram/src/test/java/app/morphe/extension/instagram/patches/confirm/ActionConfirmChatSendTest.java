package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class ActionConfirmChatSendTest {
    @Test
    public void anApprovedGroupChatIsCreatedOnlyForThePeopleAskedAbout() {
        Object screen = new Object();
        List<Object> people = Arrays.asList("alice", "bob");
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(screen, Collections.singletonList(people), () -> seen.add(
                ActionConfirm.allowGroupChatCreate(new Object[]{null, null, screen, people}, Object.class, "unused")));
        boolean dropped = ActionConfirm.runConfirmed(screen, Collections.singletonList(people), () -> seen.add(
                ActionConfirm.allowGroupChatCreate(new Object[]{null, null, screen, Arrays.asList("alice", "bob")},
                        Object.class, "unused")));

        assertEquals(Arrays.asList(true, false), seen);
        assertTrue(done);
        assertFalse(dropped);
    }

    /** Stands in for the chat composer: its {@code input} field returns the typed text. */
    static final class Composer {
        private final Input input;

        Composer(Input input) {
            this.input = input;
        }
    }

    public interface Input {
        String text();
    }

    @Test
    public void anApprovedMessageIsSentOnlyWithTheTextAskedAbout() {
        String[] typed = {"hi there"};
        Composer composer = new Composer(() -> typed[0]);
        List<Object> asked = Arrays.asList("hi there", false);
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(composer, asked, () -> seen.add(
                ActionConfirm.allowMessageSend(composer, false, "input", "text", "unused")));
        typed[0] = "hi where";
        boolean dropped = ActionConfirm.runConfirmed(composer, asked, () -> seen.add(
                ActionConfirm.allowMessageSend(composer, false, "input", "text", "unused")));

        assertEquals(Arrays.asList(true, false), seen);
        assertTrue(done);
        assertFalse(dropped);
    }

    @Test
    public void sheetApprovalTracksThePostHolderAndTextRatherThanTheInsightsHost() {
        Object[] refs = new Object[12];
        refs[1] = new Object();
        refs[7] = new Object();
        refs[8] = new Object();
        refs[9] = "draft";
        List<Object> asked = Arrays.asList(refs[9], refs[8]);
        Runnable replay = () -> ActionConfirm.allowCommentSend(refs, false, Object.class, "unused");

        assertTrue(ActionConfirm.runConfirmed(refs[1], asked, replay));
        refs[8] = new Object();
        assertFalse(ActionConfirm.runConfirmed(refs[1], asked, replay));
        refs[8] = asked.get(1);
        refs[9] = "edited";
        assertFalse(ActionConfirm.runConfirmed(refs[1], asked, replay));
    }

    @Test
    public void anEditIsSentWithoutReadingTheComposer() {
        int[] reads = {0};
        Composer composer = new Composer(() -> {
            reads[0]++;
            return "fixed typo";
        });

        assertTrue(ActionConfirm.allowMessageSend(composer, true, "input", "text", "unused"));
        assertTrue(ActionConfirm.allowMessageSend(null, false, "input", "text", "unused"));
        assertEquals(0, reads[0]);
    }
}
