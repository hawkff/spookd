package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class DoubleTapConfirmTest {
    private static final Set<String> POSTS_ONLY =
            new HashSet<>(Arrays.asList(ActionConfirm.POSTS));

    @Test
    public void onlySelectedSurfacesAreAsked() {
        assertTrue(ActionConfirm.asksDoubleTap(POSTS_ONLY, ActionConfirm.POSTS, () -> false));
        assertFalse(ActionConfirm.asksDoubleTap(POSTS_ONLY, ActionConfirm.REELS, () -> false));
        assertFalse(ActionConfirm.asksDoubleTap(Collections.emptySet(), ActionConfirm.POSTS, () -> false));
    }

    @Test
    public void disabledDoubleTapLikeWinsOverTheQuestion() {
        assertFalse(ActionConfirm.asksDoubleTap(POSTS_ONLY, ActionConfirm.POSTS, () -> true));
    }

    @Test
    public void disabledSwitchIsReadOnlyForSelectedSurfaces() {
        AtomicInteger reads = new AtomicInteger();
        ActionConfirm.asksDoubleTap(POSTS_ONLY, ActionConfirm.REELS, () -> reads.incrementAndGet() > 0);
        assertEquals(0, reads.get());
    }

    @Test
    public void copiedTapIsRecycledOnceWhenApprovalIsFollowedByDismissal() {
        AtomicInteger recycles = new AtomicInteger();
        Runnable recycle = ActionConfirm.once(recycles::incrementAndGet);

        recycle.run();
        recycle.run();

        assertEquals(1, recycles.get());
    }

    @Test
    public void approvedDoubleTapReplaysOnTheSameListenerOnly() {
        Object listener = new Object();
        Object other = new Object();
        Boolean[] seen = new Boolean[2];

        boolean done = ActionConfirm.runConfirmed(listener, Collections.emptyList(), () -> {
            seen[0] = ActionConfirm.replayVerdict(listener, Collections.emptyList());
            seen[1] = ActionConfirm.replayVerdict(other, Collections.emptyList());
        });

        assertTrue(done);
        assertEquals(Boolean.TRUE, seen[0]);
        assertNull(seen[1]);
    }
}
