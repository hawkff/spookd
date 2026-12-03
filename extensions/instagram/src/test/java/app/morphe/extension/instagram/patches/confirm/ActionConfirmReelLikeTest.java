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

    @Test
    public void detachThenReattachCannotReviveAnApproval() {
        Object view = new Object();
        ActionConfirm.ReelLikeOrigin origin = new ActionConfirm.ReelLikeOrigin(view, new Object(), new Object(), List.of());
        origin.onViewDetachedFromWindow(null);
        origin.onViewAttachedToWindow(null);
        assertDropped(origin);
    }

    @Test
    public void nativeUnbindAndRemountInvalidateEvenWhenTheObjectsAreUnchanged() {
        Object view = new Object();
        ActionConfirm.ReelLikeOrigin origin = new ActionConfirm.ReelLikeOrigin(view, new Object(), new Object(), List.of());
        origin.bindingChanged(new Object());
        List<Object> sent = new ArrayList<>();
        assertTrue(ActionConfirm.runConfirmed(view, origin.state, () -> origin.replay(() -> sent.add(view))));
        assertEquals(List.of(view), sent);
        origin.bindingChanged(view); // unmounted
        origin.bindingChanged(view); // mounted with the exact same node and model
        assertDropped(origin);
    }

    @Test
    public void sameHolderReplacingXWithYThenXCannotReviveAnApproval() {
        Object view = new Object();
        Object holder = new Object();
        Object tap = new Object();
        ActionConfirm.ReelLikeOrigin origin = new ActionConfirm.ReelLikeOrigin(view, holder, tap, List.of(tap));
        origin.delegateChanged(new Object(), new Object());
        origin.delegateChanged(holder, tap);
        List<Object> sent = new ArrayList<>();
        assertTrue(ActionConfirm.runConfirmed(view, origin.state, () -> origin.replay(() -> sent.add(tap))));
        assertEquals(List.of(tap), sent);
        origin.delegateChanged(holder, new Object());
        origin.delegateChanged(holder, tap);
        assertDropped(origin);
    }

    @Test
    public void aMissingBindingOrUnavailablePromptBlocksTheTapWithFeedback() {
        List<String> feedback = new ArrayList<>();
        Runnable notDone = () -> feedback.add("not done");
        assertFalse(ActionConfirm.holdReelLike(null, () -> {
            throw new AssertionError("Must not open a prompt for an unbound heart");
        }, notDone));
        ActionConfirm.ReelLikeOrigin origin = new ActionConfirm.ReelLikeOrigin(new Object(), new Object(), new Object(), List.of());
        assertFalse(ActionConfirm.holdReelLike(origin, () -> false, notDone));
        assertFalse(ActionConfirm.holdReelLike(origin, () -> { throw new IllegalStateException("cannot show"); }, notDone));
        assertFalse(ActionConfirm.holdReelLike(origin, () -> true, notDone));
        assertEquals(List.of("not done", "not done", "not done"), feedback);
    }

    private static void assertDropped(ActionConfirm.ReelLikeOrigin origin) {
        List<Object> sent = new ArrayList<>();
        assertFalse(ActionConfirm.runConfirmed(origin.view, origin.state, () -> origin.replay(() -> sent.add(origin.view))));
        assertTrue(sent.isEmpty());
    }
}
