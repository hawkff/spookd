package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class CapturedPostConfirmTest {
    private Object currentNativeSession;

    public static final class Session {
        String id = "account-a";
        boolean stopped;
        public String getUserId() { return id; }
        public boolean isStopped() { return stopped; }
    }

    public static final class FeedState {
        public int selectedIndex;
        public int position;
        public FeedState() { }
    }

    @Test
    public void ordinaryFeedStateReadsAreUnchanged() {
        Object original = new Object();
        assertSame(original, ActionConfirm.capturedFeedState(original));
    }

    @Test
    public void cancelNeverRunsOptimisticStateOrDispatchAndCannotBeApprovedLater() {
        AtomicInteger optimistic = new AtomicInteger();
        AtomicInteger dispatch = new AtomicInteger();
        CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(() -> true, () -> {
            optimistic.incrementAndGet();
            dispatch.incrementAndGet();
        });
        assertEquals(0, optimistic.get());
        assertEquals(0, dispatch.get());
        pending.cancel();
        assertFalse(pending.approve());
        assertEquals(0, optimistic.get());
        assertEquals(0, dispatch.get());
    }

    @Test
    public void pendingHelperDeliversTheSuppliedTargetOnce() {
        Session account = new Session();
        currentNativeSession = account;
        Object[] target = {"parent", "child-x", 0};
        List<Object> sent = new ArrayList<>();
        AtomicInteger optimistic = new AtomicInteger();
        CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(target,
                () -> currentAccount(account, "account-a"), optimistic::incrementAndGet,
                () -> sent.add(target));
        assertTrue(pending.approve());
        assertFalse(pending.approve());
        assertEquals(1, optimistic.get());
        assertEquals(1, sent.size());
        assertSame(target, sent.get(0));
        assertEquals("child-x", ((Object[]) sent.get(0))[1]);
    }

    @Test
    public void feedStateCopyKeepsIndexAndPositionWhenOriginalChanges() throws Exception {
        FeedState liveState = new FeedState();
        liveState.selectedIndex = 2;
        liveState.position = 7;
        FeedState snapshot = (FeedState) CapturedPostConfirm.copyFeedState(liveState);
        liveState.selectedIndex = 0;
        liveState.position = 99;
        assertEquals(2, snapshot.selectedIndex);
        assertEquals(7, snapshot.position);
    }

    @Test
    public void cachedAccountSwitchLogoutAccountIdDriftAndStoppedSessionRejectApproval() {
        for (int drift = 0; drift < 4; drift++) {
            Session session = new Session();
            currentNativeSession = session;
            AtomicInteger calls = new AtomicInteger();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(
                    () -> currentAccount(session, "account-a"), calls::incrementAndGet);
            if (drift == 0) currentNativeSession = new Session();
            if (drift == 1) session.id = "account-b";
            if (drift == 2) session.stopped = true;
            if (drift == 3) currentNativeSession = null;
            assertFalse(pending.approve());
            assertEquals(0, calls.get());
        }
    }

    @Test
    public void nativeLikeOrRepostStateDriftRejectsWithoutOptimisticStateAndConsumesTheApproval() {
        for (String action : List.of("like", "repost")) {
            AtomicBoolean nativeActionAvailable = new AtomicBoolean(true);
            List<String> calls = new ArrayList<>();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(nativeActionAvailable::get,
                    () -> { calls.add(action + " optimistic"); calls.add(action + " dispatch"); });
            nativeActionAvailable.set(false);
            assertFalse(pending.approve());
            nativeActionAvailable.set(true);
            assertFalse(pending.approve());
            assertTrue(calls.isEmpty());
        }
    }

    @Test
    public void synchronousAccountOrActionDriftInOptimisticCallbackRejectsDispatch() {
        for (boolean accountDrift : List.of(true, false)) {
            Session session = new Session();
            currentNativeSession = session;
            AtomicBoolean actionAvailable = new AtomicBoolean(true);
            AtomicInteger optimistic = new AtomicInteger();
            AtomicInteger dispatch = new AtomicInteger();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(new Object(),
                    () -> currentAccount(session, "account-a") && actionAvailable.get(), () -> {
                        optimistic.incrementAndGet();
                        if (accountDrift) currentNativeSession = new Session();
                        else actionAvailable.set(false);
                    }, dispatch::incrementAndGet);
            assertFalse(pending.approve());
            assertEquals(1, optimistic.get());
            assertEquals(0, dispatch.get());
            currentNativeSession = session;
            actionAvailable.set(true);
            assertFalse(pending.approve());
        }
    }

    @Test
    public void nativeAccountGuardBecomingBlockingRejectsBeforeEffectsOrDispatch() {
        for (int stage = 0; stage < 3; stage++) {
            int driftStage = stage;
            Object target = new Object();
            AtomicBoolean nativeAccountBlocked = new AtomicBoolean(false);
            AtomicInteger optimistic = new AtomicInteger();
            AtomicInteger dispatch = new AtomicInteger();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(target,
                    () -> !nativeAccountBlocked.get(), () -> {
                        optimistic.incrementAndGet();
                        if (driftStage == 1) nativeAccountBlocked.set(true);
                    }, () -> {
                        if (driftStage == 2) nativeAccountBlocked.set(true);
                        CapturedPostConfirm.requireStillValid(target);
                        dispatch.incrementAndGet();
                    });
            if (stage == 0) nativeAccountBlocked.set(true);
            if (stage == 2) assertThrows(IllegalStateException.class, pending::approve);
            else assertFalse(pending.approve());
            assertEquals(stage == 0 ? 0 : 1, optimistic.get());
            assertEquals(0, dispatch.get());
        }
    }

    @Test
    public void finalNativeDispatchGuardRejectsSynchronousDriftAfterApproval() {
        for (boolean accountDrift : List.of(true, false)) {
            Session session = new Session();
            currentNativeSession = session;
            Object target = new Object();
            AtomicBoolean actionAvailable = new AtomicBoolean(true);
            AtomicInteger optimistic = new AtomicInteger();
            AtomicInteger dispatch = new AtomicInteger();
            AtomicBoolean unrelatedPassed = new AtomicBoolean();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(target,
                    () -> currentAccount(session, "account-a") && actionAvailable.get(), null, () -> {
                        optimistic.incrementAndGet();
                        if (accountDrift) currentNativeSession = new Session();
                        else actionAvailable.set(false);
                        CapturedPostConfirm.requireStillValid(new Object());
                        unrelatedPassed.set(true);
                        CapturedPostConfirm.requireStillValid(target);
                        dispatch.incrementAndGet();
                    });
            assertThrows(IllegalStateException.class, pending::approve);
            assertTrue(unrelatedPassed.get());
            assertEquals(1, optimistic.get());
            assertEquals(0, dispatch.get());
            CapturedPostConfirm.requireStillValid(target);
        }
    }

    private boolean currentAccount(Session session, String capturedAccount) {
        try {
            return CapturedPostConfirm.currentAccount(session, capturedAccount, currentNativeSession);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
