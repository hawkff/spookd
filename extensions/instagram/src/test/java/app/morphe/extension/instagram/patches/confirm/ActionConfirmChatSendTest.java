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

    @Test
    public void anApprovedMessageIsSentOnlyWithTheTextAskedAbout() {
        Object composer = new Object();
        List<Object> asked = Arrays.asList("hi there", false);
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(composer, asked, () -> seen.add(
                ActionConfirm.allowMessageSend(composer, "hi there", false, Object.class, "unused")));
        boolean dropped = ActionConfirm.runConfirmed(composer, asked, () -> seen.add(
                ActionConfirm.allowMessageSend(composer, "hi where", false, Object.class, "unused")));

        assertEquals(Arrays.asList(true, false), seen);
        assertTrue(done);
        assertFalse(dropped);
    }

    @Test
    public void editsAndBlankTextAreNotAsked() {
        assertTrue(ActionConfirm.allowMessageSend(new Object(), "fixed typo", true, Object.class, "unused"));
        assertTrue(ActionConfirm.allowMessageSend(new Object(), "  ", false, Object.class, "unused"));
        assertTrue(ActionConfirm.allowMessageSend(new Object(), null, false, Object.class, "unused"));
    }
}
