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
}
