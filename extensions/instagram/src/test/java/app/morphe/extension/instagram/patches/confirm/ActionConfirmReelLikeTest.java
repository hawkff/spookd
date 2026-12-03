/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class ActionConfirmReelLikeTest {
    @Test
    public void onlyAnEnabledPlainHeartThatIsNotAlreadyLikedIsAsked() {
        Object[] refs = new Object[10];
        assertTrue(ActionConfirm.reelLikeNeedsConfirmation(refs, true, false));
        assertFalse(ActionConfirm.reelLikeNeedsConfirmation(refs, false, false));
        assertFalse(ActionConfirm.reelLikeNeedsConfirmation(refs, true, true));
        refs[8] = "reaction_asset";
        assertFalse(ActionConfirm.reelLikeNeedsConfirmation(refs, true, false));
    }

    @Test
    public void approvalRequiresTheSameLiveBindingAndAnUnlikedReelAndRunsOnce() {
        Object heart = new Object();
        List<Object> asked = Arrays.asList(new Object(), new Object(), new Object()); // tap, session, media
        List<Boolean> results = new ArrayList<>();
        Runnable replay = ActionConfirm.once(() -> results.add(ActionConfirm.reelLikeReplay(heart, asked, () -> true)));
        assertNull(ActionConfirm.reelLikeReplay(heart, asked, () -> { throw new AssertionError(); }));
        assertTrue(ActionConfirm.runConfirmed(heart, asked, () -> {
            replay.run();
            replay.run();
        }));
        for (int changed = 0; changed < asked.size(); changed++) {
            List<Object> rebound = new ArrayList<>(asked);
            rebound.set(changed, new Object());
            assertFalse(ActionConfirm.runConfirmed(heart, asked, () -> results.add(
                    ActionConfirm.reelLikeReplay(heart, rebound, () -> { throw new AssertionError(); }))));
        }
        assertFalse(ActionConfirm.runConfirmed(heart, asked, () -> results.add(
                ActionConfirm.reelLikeReplay(heart, asked, () -> false))));
        assertEquals(Arrays.asList(true, false, false, false, false), results);
    }
}
