package app.morphe.extension.instagram.patches.confirm;

import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        CapturedAccountActionTestSupport.AccountReader.class, CapturedAccountActionTestSupport.CurrentActivity.class,
        CapturedAccountActionTestSupport.PlatformDialogStyle.class, CapturedAccountActionTestSupport.Strings.class,
        FollowRequestConfirmTest.NativeRequests.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class FollowRequestConfirmTest extends CapturedAccountActionTestSupport {
    static int state;
    static int lookups;
    static int effects;
    static Object delayedCallback;
    static String deliveredTarget;
    static Runnable idRead;
    static Object queuedDelete;
    static int deleteCallbacks;
    final Model model = new Model();

    static class Model { String id = "requester-A"; }
    public interface LookupCallback {
        Object FWL(String id, Object continuation);
        Object Fjv(Object failure, Object continuation);
        Object Ga1(Object success, Object continuation);
    }
    public static class ReusedCallback implements LookupCallback {
        final Object result = new Object();
        RuntimeException failure;
        int preflights;
        int failures;
        int successes;
        @Override public Object FWL(String id, Object continuation) { preflights++; return result; }
        @Override public Object Fjv(Object error, Object continuation) {
            if (failure != null) throw failure;
            failures++;
            return result;
        }
        @Override public Object Ga1(Object success, Object continuation) { successes++; return result; }
    }
    static class Event {
        final Object callback;
        final Model user;
        Event(Object callback, Model user) { this.callback = callback; this.user = user; }
    }
    static class UserCallback {
        final Object session;
        UserCallback(Object session) { this.session = session; }
        void invoke(Model user) {
            if (FollowRequestConfirm.allowCallback(this, user)) {
                effects++;
                deliveredTarget = user.id;
            }
        }
    }

    static class ModelCallback {
        final Object session;
        final boolean publishCounts;
        int counts;
        int relationshipUpdates;
        ModelCallback(Object session, boolean publishCounts) { this.session = session; this.publishCounts = publishCounts; }
        void invoke(Model model) {
            if (!FollowRequestConfirm.allowModelCallback(this, model, session, model)) return;
            Legacy.accept(activity, null, session, new Object(), model, true);
            if (publishCounts) counts++; else relationshipUpdates++;
        }
    }

    @Implements(value = FollowRequestConfirm.class, isInAndroidSdk = false)
    public static class NativeRequests {
        @Implementation protected static int requestState(Object session, String target) { return state; }
        @Implementation protected static String legacyTarget(Object model) { return ((Model) model).id; }
        @Implementation protected static String activityTarget(Object[] args) {
            return state == 0 ? null : ((Model) args[3]).id;
        }
        @Implementation protected static void dispatchActivity(Object[] args) {
            if (FollowRequestConfirm.allowActivity(args) && FollowRequestConfirm.allowActivityUser(args[3])) {
                effects++;
                deliveredTarget = ((Model) args[3]).id;
            }
        }
        @Implementation protected static Class<?> bloksCallbackType() { return LookupCallback.class; }
        @Implementation protected static void dispatchBloks(Object session, String target, int arg, Object callback) {
            lookups++;
            delayedCallback = callback;
            deliveredTarget = target;
        }
        @Implementation protected static Object controllerSession(Object controller) { return controller; }
        @Implementation protected static Object callbackSession(Object callback) { return ((UserCallback) callback).session; }
        @Implementation protected static void dispatchCallback(Object callback, Object user) {
            if (callback instanceof ModelCallback) ((ModelCallback) callback).invoke((Model) user);
            else ((UserCallback) callback).invoke((Model) user);
        }
        @Implementation protected static String callbackModelTarget(Object model) { return ((Model) model).id; }
        @Implementation protected static void dispatchLegacyDelete(Object user, Object controller, int position) {
            deleteCallbacks++;
            FollowRequestConfirm.captureDeleteContinuation(queuedDelete);
        }
        @Implementation protected static Object useCaseSession(Object useCase) { return useCase; }
        @Implementation protected static Object eventUser(Object event) { return ((Event) event).user; }
        @Implementation protected static Object eventCallback(Object event) { return ((Event) event).callback; }
        @Implementation protected static String modelTarget(Object model) { return ((Model) model).id; }
        @Implementation protected static String userId(Object user) {
            if (idRead != null) idRead.run();
            return ((Model) user).id;
        }
        @Implementation protected static boolean userPending(Object user) { return state != 0; }
        @Implementation protected static void dispatchUser(Object controller, Object callback, Object user, boolean last) {
            effects++;
            deliveredTarget = ((Model) user).id;
        }
    }

    @Before public void resetNativeRequests() {
        state = 1;
        lookups = effects = 0;
        delayedCallback = deliveredTarget = null;
        idRead = null;
        queuedDelete = null;
        deleteCallbacks = 0;
        for (String field : new String[]{"services", "acceptTargets", "deleteOperations", "nativeAccepts"}) {
            ((Map<?, ?>) ReflectionHelpers.getStaticField(FollowRequestConfirm.class, field)).clear();
        }
    }

    @Test public void disabledListActivityLegacyAndBloksKeepNativeFlow() {
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, false);
        FollowRequestConfirm.bindClick(button, v -> effects++, session, model.id, model, false).onClick(button);
        assertTrue(FollowRequestConfirm.allowActivity(new Object[]{null, session, null, model}));
        assertTrue(FollowRequestConfirm.allowLegacy(new Object[]{null, null, session, null, model}, false, Legacy.class, "accept"));
        assertTrue(FollowRequestConfirm.allowBloks(session, model.id, 0, new Object()));
        assertEquals(1, effects);
        assertFalse(FollowRequestConfirm.shouldCheckAccept(new Object()));
        assertNull(dialog());
    }

    @Test public void listAcceptAndDeleteCancelBeforeOptimisticWork() {
        for (boolean delete : new boolean[]{false, true}) {
            FollowRequestConfirm.bindClick(button, v -> effects++, session, model.id, model, delete).onClick(button);
            assertEquals(0, effects);
            cancel();
            assertEquals(0, effects);
        }
    }

    @Test public void listApprovalUsesCapturedListenerAfterRebindExactlyOnce() {
        View.OnClickListener original = FollowRequestConfirm.bindClick(button, v -> {
            effects++;
            deliveredTarget = model.id;
        }, session, model.id, model, false);
        original.onClick(button);
        TextView message = dialog().findViewById(android.R.id.message);
        assertEquals("Account: account-A\nTarget: requester-A", message.getText().toString());
        button.setOnClickListener(v -> fail("Replacement row must not receive the old approval"));
        AlertDialog first = dialog();
        first.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        first.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(1, effects);
        assertEquals("requester-A", deliveredTarget);
    }

    @Test public void pendingAndActiveAccountDriftRejectListApproval() {
        FollowRequestConfirm.bindClick(button, v -> effects++, session, model.id, model, false).onClick(button);
        state = 0;
        approve();
        assertEquals(0, effects);
        state = 1;
        FollowRequestConfirm.bindClick(button, v -> effects++, session, model.id, model, true).onClick(button);
        active = new Object();
        approve();
        assertEquals(0, effects);
    }

    @Test public void dismissedOrPausedDialogCannotApproveQueuedPositive() {
        FollowRequestConfirm.bindClick(button, v -> effects++, session, model.id, model, false).onClick(button);
        AlertDialog held = dialog();
        held.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        held.dismiss();
        idle();
        assertEquals(0, effects);
    }

    @Test public void activityRebindDoesNotChangeCapturedDispatch() {
        Object[] args = {null, session, null, model, null, null, null};
        assertFalse(FollowRequestConfirm.allowActivity(args));
        args[3] = new Model();
        ((Model) args[3]).id = "requester-B";
        approve();
        assertEquals(1, effects);
        assertEquals("requester-A", deliveredTarget);
    }

    @Test public void activityModelMutationAndPendingDriftCannotBecomeFollow() {
        Object[] args = {null, session, null, model, null, null, null};
        assertFalse(FollowRequestConfirm.allowActivity(args));
        model.id = "requester-B";
        approve();
        assertEquals(0, effects);
        model.id = "requester-A";
        assertFalse(FollowRequestConfirm.allowActivity(args));
        state = 0;
        approve();
        assertEquals(0, effects);
    }

    public static class Legacy {
        public static void accept(Object activity, Object module, Object session, Object callback, Object model, boolean last) {
            if (FollowRequestConfirm.allowLegacy(new Object[]{activity, module, session, callback, model}, last,
                    Legacy.class, "accept")) effects++;
        }
    }

    @Test public void legacyCancelAndApprovalOnceAndLateServiceAccountCheck() {
        Object callback = new Object();
        Legacy.accept(activity, null, session, callback, model, false);
        assertEquals(0, effects);
        cancel();
        Legacy.accept(activity, null, session, callback, model, false);
        approve();
        assertEquals(1, effects);
        active = new Object();
        assertFalse(FollowRequestConfirm.allowService(session, model.id, callback));
    }

    @Test public void servicePermitIsBoundToCallbackAndConsumedOnce() {
        Object callback = new Object();
        Legacy.accept(activity, null, session, callback, model, false);
        approve();
        assertFalse(FollowRequestConfirm.startAccept(session, model.id, new Object()));
        assertTrue(FollowRequestConfirm.shouldCheckAccept(callback));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        state = 0; // Native preflight clears incoming-request state before the API call.
        assertFalse(FollowRequestConfirm.allowService(session, model.id, new Object()));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, callback));
    }

    @Test public void bloksCancelDoesNotLookupAndDelayedApprovalUsesFixedRequesterOnce() {
        Object callback = new Object();
        assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 7, callback));
        cancel();
        assertEquals(0, lookups);
        assertEquals(0, effects);
        assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 7, callback));
        approve();
        assertEquals(1, lookups);
        assertEquals(0, effects);
        assertNotSame(callback, delayedCallback);
        FollowRequestConfirm.acceptUser(session, delayedCallback, model, false);
        FollowRequestConfirm.acceptUser(session, delayedCallback, model, false);
        assertEquals(1, effects);
        assertEquals("requester-A", deliveredTarget);
    }

    @Test public void earlyUserCallbackCancelSkipsItsOptimisticWorkAndApprovalUsesCapturedUser() {
        UserCallback callback = new UserCallback(session);
        callback.invoke(model);
        assertEquals(0, effects);
        cancel();
        assertEquals(0, effects);
        callback.invoke(model);
        approve();
        assertEquals(1, effects);
        assertEquals("requester-A", deliveredTarget);
    }

    @Test public void asyncListHandoffPinsItsModelAndCallbackUntilTheServiceRead() {
        FollowRequestConfirm.bindClick(button, v -> {}, session, model.id, model, false).onClick(button);
        approve();
        Object callback = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, callback));
        assertFalse(FollowRequestConfirm.bindServiceTarget(session, model.id, model, new Object()));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, callback));
    }

    private Map<?, ?> pendingAcceptTargets() {
        return ReflectionHelpers.getStaticField(FollowRequestConfirm.class, "acceptTargets");
    }

    @Test public void boundAcceptTargetIsReleasedButItsCallbackStillRejectsReplay() {
        approveList(session, false, () -> {});
        assertEquals(1, pendingAcceptTargets().size());
        Object callback = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, callback));
        assertTrue(pendingAcceptTargets().isEmpty());
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, false);
        assertFalse(FollowRequestConfirm.allowService(session, model.id, callback));
        assertTrue(pendingAcceptTargets().isEmpty());
    }

    @Test public void legacyListBindingAlsoReleasesItsPendingAcceptTarget() {
        Object callback = new Object();
        approveList(session, false, () -> Legacy.accept(activity, null, session, callback, model, false));
        assertEquals(1, effects);
        assertTrue(pendingAcceptTargets().isEmpty());
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, callback));
    }

    @Test public void callbackBindingReleasesOnlyTheMatchingPendingPermit() {
        Object eventCallback = new Object();
        FollowRequestConfirm.allowBloks(session, model.id, 0, eventCallback);
        approve();
        approveList(session, false, () -> {});
        Event replacement = new Event(delayedCallback, model);
        idRead = () -> {
            idRead = null;
            assertTrue(FollowRequestConfirm.allowUseCaseEvent(session, replacement));
        };
        Object originalCallback = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, originalCallback));
        assertEquals(1, pendingAcceptTargets().size());
        Object replacementCallback = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, replacementCallback));
        assertTrue(pendingAcceptTargets().isEmpty());
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, originalCallback));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, replacementCallback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, originalCallback));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, originalCallback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, replacementCallback));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, replacementCallback));
    }

    @Test public void asyncListPayloadCannotChangeTheCapturedRequester() {
        FollowRequestConfirm.bindClick(button, v -> {}, session, model.id, model, false).onClick(button);
        approve();
        String captured = model.id;
        model.id = "requester-B";
        assertFalse(FollowRequestConfirm.bindServiceTarget(session, captured, model, new Object()));
    }

    @Test public void requestsEventConsumerClaimsTheSameDelayedBloksPermitOnce() {
        Object callback = new Object();
        FollowRequestConfirm.allowBloks(session, model.id, 0, callback);
        approve();
        Object lookup = delayedCallback;
        Event event = new Event(lookup, model);
        assertTrue(FollowRequestConfirm.allowUseCaseEvent(session, event));
        assertFalse(FollowRequestConfirm.allowUseCaseEvent(session, event));
        Object serviceCallback = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, serviceCallback));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, serviceCallback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, serviceCallback));
        FollowRequestConfirm.acceptUser(session, lookup, model, false);
        assertEquals(0, effects);
    }

    @Test public void requestsEventConsumerRejectsChangedAccountBeforeItsNativeWork() {
        Object callback = new Object();
        FollowRequestConfirm.allowBloks(session, model.id, 0, callback);
        approve();
        active = new Object();
        assertFalse(FollowRequestConfirm.allowUseCaseEvent(session, new Event(delayedCallback, model)));
        assertEquals(0, effects);
    }

    private void approveList(Object account, boolean delete, Runnable dispatch) {
        FollowRequestConfirm.bindClick(button, v -> dispatch.run(), account, model.id, model, delete).onClick(button);
        approve();
    }

    @Test public void approvedDeleteKeepsItsOwnOptimisticStateChangeAndChecksAccountAtSend() {
        Object continuation = new Object();
        Object callback = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertTrue(FollowRequestConfirm.allowDeleteStart(session, model.id, continuation, false));
        assertTrue(FollowRequestConfirm.bindDeleteModel(session, model.id, model, continuation, callback));
        state = 0;
        assertTrue(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
        assertFalse(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
    }

    @Test public void approvedDelayedDeleteRejectsChangedAccountAndPayloadPermanently() {
        Object continuation = new Object();
        Object callback = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertTrue(FollowRequestConfirm.allowDeleteStart(session, model.id, continuation, false));
        assertTrue(FollowRequestConfirm.bindDeleteModel(session, model.id, model, continuation, callback));
        active = new Object();
        assertFalse(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
        active = session;
        assertFalse(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
        assertFalse(FollowRequestConfirm.startDelete(continuation, session, model.id));
    }

    @Test public void nativeDeclineAndResponseOnlyFlowsWithoutOurListPermitStayNative() {
        Object continuation = new Object();
        Object callback = new Object();
        assertTrue(FollowRequestConfirm.allowDeleteStart(session, "unrelated", continuation, false));
        assertTrue(FollowRequestConfirm.bindDeleteModel(session, "unrelated", model, continuation, callback));
        assertTrue(FollowRequestConfirm.allowDeleteStart(session, model.id, new Object(), true));
        assertTrue(FollowRequestConfirm.allowDeleteService(callback, session, "unrelated", model));
        assertEquals(0, effects);
        assertNull(dialog());
    }

    @Test public void wrongAccountOrAcceptHandoffCannotEraseAnOutstandingDelete() {
        Object continuation = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertFalse(FollowRequestConfirm.bindServiceTarget(session, model.id, model, new Object()));
        Object other = new Object();
        active = other;
        assertFalse(FollowRequestConfirm.bindServiceTarget(other, model.id, model, new Object()));
        active = session;
        assertTrue(FollowRequestConfirm.startDelete(continuation, session, model.id));
        active = other;
        assertFalse(FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null));
        assertFalse(FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null));
    }

    @Test public void competingAccountsAndActionsKeepSeparateCapturedOperations() {
        Object original = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(original));
        assertTrue(FollowRequestConfirm.startDelete(original, session, model.id));
        Object other = new Object();
        active = other;
        Object replacement = new Object();
        approveList(other, true, () -> FollowRequestConfirm.captureDeleteContinuation(replacement));
        assertTrue(FollowRequestConfirm.startDelete(replacement, other, model.id));
        approveList(other, false, () -> {});
        Object accept = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(other, model.id, model, accept));
        assertTrue(FollowRequestConfirm.startAccept(other, model.id, accept));
        assertFalse(FollowRequestConfirm.allowDeleteService(original, session, model.id, null));
        assertTrue(FollowRequestConfirm.allowDeleteService(replacement, other, model.id, null));
        assertTrue(FollowRequestConfirm.allowService(other, model.id, accept));
    }

    @Test public void newApprovalCannotReplaceTheAuthorizationOfAnExistingCoroutine() {
        Object old = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(old));
        assertTrue(FollowRequestConfirm.startDelete(old, session, model.id));
        Object fresh = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(fresh));
        assertTrue(FollowRequestConfirm.startDelete(fresh, session, model.id));
        active = new Object();
        assertFalse(FollowRequestConfirm.allowDeleteService(old, session, model.id, null));
        active = session;
        assertFalse(FollowRequestConfirm.allowDeleteService(old, session, model.id, null));
        assertTrue(FollowRequestConfirm.allowDeleteService(fresh, session, model.id, null));
    }

    @Test public void deleteModelAndCallbackBindingCannotBeRetargetedOrRetagged() {
        Object continuation = new Object();
        Object callback = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertTrue(FollowRequestConfirm.startDelete(continuation, session, model.id));
        assertTrue(FollowRequestConfirm.bindDeleteModel(session, model.id, model, continuation, callback));
        Object another = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(another));
        assertTrue(FollowRequestConfirm.startDelete(another, session, model.id));
        assertFalse(FollowRequestConfirm.bindDeleteModel(session, model.id, model, another, callback));
        String captured = model.id;
        model.id = "requester-B";
        assertFalse(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
        model.id = captured;
        assertFalse(FollowRequestConfirm.allowDeleteService(callback, session, model.id, model));
    }

    @Test public void consumedCapturedDeleteDoesNotRetagASeparateNativeDecline() {
        Object captured = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(captured));
        assertTrue(FollowRequestConfirm.startDelete(captured, session, model.id));
        assertTrue(FollowRequestConfirm.allowDeleteService(captured, session, model.id, null));
        assertFalse(FollowRequestConfirm.allowDeleteService(captured, session, model.id, null));
        Object nativeContinuation = new Object();
        assertTrue(FollowRequestConfirm.startDelete(nativeContinuation, session, model.id));
        assertTrue(FollowRequestConfirm.allowDeleteService(nativeContinuation, session, model.id, null));
    }

    @Test public void reentrantServiceReadAndDisabledRetryCannotReleaseASecondDelete() {
        Object continuation = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertTrue(FollowRequestConfirm.startDelete(continuation, session, model.id));
        boolean[] reentrant = {true};
        idRead = () -> {
            idRead = null;
            reentrant[0] = FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null);
        };
        assertTrue(FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null));
        assertFalse(reentrant[0]);
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, false);
        assertFalse(FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null));
    }

    @Test public void concurrentServiceConsumersReleaseOnlyOneCapturedDelete() throws Exception {
        Object continuation = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(continuation));
        assertTrue(FollowRequestConfirm.startDelete(continuation, session, model.id));
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger releases = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Runnable consume = () -> {
            try {
                start.await();
                if (FollowRequestConfirm.allowDeleteService(continuation, session, model.id, null)) releases.incrementAndGet();
            } catch (Throwable t) { failure.compareAndSet(null, t); }
        };
        Thread first = new Thread(consume);
        Thread second = new Thread(consume);
        first.setDaemon(true);
        second.setDaemon(true);
        try {
            first.start();
            second.start();
            start.countDown();
            first.join(5000);
            second.join(5000);
            assertFalse(first.isAlive());
            assertFalse(second.isAlive());
            assertNull(failure.get());
            assertEquals(1, releases.get());
        } finally {
            first.interrupt();
            second.interrupt();
        }
    }

    @Test public void legacyReviewCallbackAndCoroutineClonesKeepTheSameAuthorization() {
        Object timer = new Object();
        Object callback = new Object();
        queuedDelete = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(timer));
        FollowRequestConfirm.inheritDeleteContinuation(timer, callback);
        FollowRequestConfirm.dispatchDeleteCallback(callback, model, new Object(), 0);
        FollowRequestConfirm.dispatchDeleteCallback(callback, model, new Object(), 0);
        assertEquals(1, deleteCallbacks);
        Object clone = new Object();
        FollowRequestConfirm.inheritDeleteContinuation(queuedDelete, clone);
        assertTrue(FollowRequestConfirm.startDelete(clone, session, model.id));
        state = 0;
        assertTrue(FollowRequestConfirm.allowDeleteService(clone, session, model.id, null));
        assertFalse(FollowRequestConfirm.allowDeleteService(clone, session, model.id, null));
    }

    @Test public void rejectedLegacyReviewCannotReviveThroughAnotherCoroutineClone() {
        Object timer = new Object();
        Object callback = new Object();
        approveList(session, true, () -> FollowRequestConfirm.captureDeleteContinuation(timer));
        FollowRequestConfirm.inheritDeleteContinuation(timer, callback);
        active = new Object();
        FollowRequestConfirm.dispatchDeleteCallback(callback, model, new Object(), 0);
        assertEquals(0, deleteCallbacks);
        active = session;
        Object clone = new Object();
        FollowRequestConfirm.inheritDeleteContinuation(timer, clone);
        assertFalse(FollowRequestConfirm.startDelete(clone, session, model.id));
        assertFalse(FollowRequestConfirm.allowDeleteService(clone, session, model.id, null));
    }

    @Test public void legacyCoroutineCaptureDoesNotTagOtherNativeModes() {
        Object otherMode = new Object();
        Object deleteMode = new Object();
        approveList(session, true, () -> {
            FollowRequestConfirm.captureLegacyDeleteContinuation(otherMode, 1);
            FollowRequestConfirm.captureLegacyDeleteContinuation(deleteMode, 0x45);
        });
        active = new Object();
        assertTrue(FollowRequestConfirm.startDelete(otherMode, session, model.id));
        assertFalse(FollowRequestConfirm.startDelete(deleteMode, session, model.id));
    }

    @Test public void undoTimerCarriesThePermitPastItsOwnOptimisticUpdate() {
        Object timer = new Object();
        approveList(session, true, () -> {
            FollowRequestConfirm.captureDeleteContinuation(timer);
            FollowRequestConfirm.startCapturedDelete(timer);
        });
        state = 0;
        Object coroutine = new Object();
        Object clone = new Object();
        FollowRequestConfirm.inheritDeleteContinuation(timer, coroutine);
        FollowRequestConfirm.inheritDeleteContinuation(coroutine, clone);
        assertTrue(FollowRequestConfirm.continueDelete(clone, session, model.id));
        active = new Object();
        assertFalse(FollowRequestConfirm.allowDeleteService(clone, session, model.id, model));
        active = session;
        assertFalse(FollowRequestConfirm.allowDeleteService(clone, session, model.id, model));
    }

    @Test public void disablingConfirmationDoesNotReleaseAnOldTaggedCoroutine() {
        FollowRequestConfirm.bindClick(button, v -> {}, session, model.id, model, false).onClick(button);
        approve();
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, false);
        active = new Object();
        assertFalse(FollowRequestConfirm.bindServiceTarget(session, model.id, model, new Object()));
    }

    @Test public void nativeReviewDirectA06RetainsItsWorkflowWithoutWhitelistingUnknownCallbacks() {
        state = 0;
        Object callback = new Object();
        FollowRequestConfirm.preserveNativeAccept(session, model, callback);
        assertTrue(FollowRequestConfirm.shouldCheckAccept(callback));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        FollowRequestConfirm.preserveNativeAccept(session, model, callback);
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, callback));
        assertFalse(FollowRequestConfirm.startAccept(session, model.id, new Object()));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, new Object()));
        assertNull(dialog());
    }

    @Test public void nativeReviewMarkerCannotAuthorizeAnotherAccountOrTarget() {
        Object callback = new Object();
        FollowRequestConfirm.preserveNativeAccept(session, model, callback);
        assertFalse(FollowRequestConfirm.startAccept(new Object(), model.id, callback));
        assertFalse(FollowRequestConfirm.allowService(session, "requester-B", callback));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, callback));
    }

    @Test public void modelCallbackCancelSkipsBothNativeCountUpdateTails() {
        for (boolean publish : new boolean[]{true, false}) {
            ModelCallback callback = new ModelCallback(session, publish);
            callback.invoke(model);
            assertEquals(0, effects);
            assertEquals(0, callback.counts);
            assertEquals(0, callback.relationshipUpdates);
            cancel();
            assertEquals(0, effects);
            assertEquals(0, callback.counts);
            assertEquals(0, callback.relationshipUpdates);
        }
    }

    @Test public void modelCallbackApprovalRunsTheCompleteCapturedContinuationOnce() {
        for (boolean publish : new boolean[]{true, false}) {
            ModelCallback callback = new ModelCallback(session, publish);
            callback.invoke(model);
            AlertDialog held = dialog();
            held.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            held.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            idle();
            assertEquals(1, callback.counts + callback.relationshipUpdates);
        }
        assertEquals(2, effects);
    }

    @Test public void modelCallbackAccountOrTargetDriftDoesNotReleaseItsTail() {
        ModelCallback callback = new ModelCallback(session, true);
        callback.invoke(model);
        active = new Object();
        approve();
        assertEquals(0, effects);
        active = session;
        callback.invoke(model);
        model.id = "requester-B";
        approve();
        assertEquals(0, effects);
        assertEquals(0, callback.counts);
    }

    private Object approveBloks(Object account, Model user, int argument, Object callback) {
        assertFalse(FollowRequestConfirm.allowBloks(account, user.id, argument, callback));
        approve();
        return delayedCallback;
    }

    @Test public void failedListDispatchReleasesItsUnboundAcceptPermit() {
        approveList(session, false, () -> { throw new IllegalStateException("launch failed"); });
        assertTrue(pendingAcceptTargets().isEmpty());
        assertFalse(FollowRequestConfirm.bindServiceTarget(session, model.id, model, new Object()));
        assertEquals(0, effects);
    }

    @Test public void failedDispatchDoesNotReleaseAReplacementOrBoundCallback() {
        Object replacement = approveBloks(session, model, 0, new Object());
        approveList(session, false, () -> {
            assertTrue(FollowRequestConfirm.allowUseCaseEvent(session, new Event(replacement, model)));
            throw new IllegalStateException("old launch failed");
        });
        assertEquals(1, pendingAcceptTargets().size());
        Object service = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, model.id, model, service));
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, service));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, service));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, service));
        Object bound = new Object();
        approveList(session, false, () -> {
            Legacy.accept(activity, null, session, bound, model, false);
            throw new IllegalStateException("render failed after binding");
        });
        assertTrue(pendingAcceptTargets().isEmpty());
        assertTrue(FollowRequestConfirm.startAccept(session, model.id, bound));
        assertTrue(FollowRequestConfirm.allowService(session, model.id, bound));
        assertFalse(FollowRequestConfirm.allowService(session, model.id, bound));
    }

    @Test public void reusedDelegateKeepsDistinctTargetLookupsAndReplayMarkers() {
        Object delegate = new Object();
        Model other = new Model();
        other.id = "requester-B";
        Object first = approveBloks(session, model, 7, delegate);
        Object second = approveBloks(session, other, 8, delegate);
        assertNotSame(first, second);
        assertTrue(first.equals(first));
        assertFalse(first.equals(second));
        assertFalse(FollowRequestConfirm.allowUseCaseEvent(session, new Event(first, other)));
        assertTrue(FollowRequestConfirm.allowUseCaseEvent(session, new Event(second, other)));
        assertFalse(FollowRequestConfirm.allowUseCaseEvent(session, new Event(second, other)));
        FollowRequestConfirm.acceptUser(session, first, model, false);
        assertEquals(0, effects);
        Object service = new Object();
        assertTrue(FollowRequestConfirm.bindServiceTarget(session, other.id, other, service));
        assertTrue(FollowRequestConfirm.startAccept(session, other.id, service));
        assertTrue(FollowRequestConfirm.allowService(session, other.id, service));
    }

    @Test public void reusedDelegateForIdenticalTargetsStillHasOneMarkerPerLookup() {
        Object delegate = new Object();
        Object first = approveBloks(session, model, 0, delegate);
        Object second = approveBloks(session, model, 0, delegate);
        FollowRequestConfirm.acceptUser(session, first, model, false);
        FollowRequestConfirm.acceptUser(session, first, model, false);
        FollowRequestConfirm.acceptUser(session, second, model, false);
        FollowRequestConfirm.acceptUser(session, second, model, false);
        assertEquals(2, effects);
    }

    @Test public void reusedDelegateSeparatesAccountsAndDeleteAuthorizations() {
        Object delegate = new Object();
        Object first = approveBloks(session, model, 0, delegate);
        Object other = new Object();
        active = other;
        Object second = approveBloks(other, model, 0, delegate);
        approveList(other, true, () -> FollowRequestConfirm.captureDeleteContinuation(delegate));
        assertTrue(FollowRequestConfirm.startDelete(delegate, other, model.id));
        FollowRequestConfirm.acceptUser(session, first, model, false);
        assertEquals(0, effects);
        FollowRequestConfirm.acceptUser(other, second, model, false);
        assertEquals(1, effects);
        assertTrue(FollowRequestConfirm.allowDeleteService(delegate, other, model.id, null));
        assertFalse(FollowRequestConfirm.allowDeleteService(delegate, other, model.id, null));
        active = session;
        FollowRequestConfirm.acceptUser(session, first, model, false);
        assertEquals(1, effects);
    }

    @Test public void perLookupProxyPreservesNativeCallbackReturnsAndExceptions() {
        ReusedCallback delegate = new ReusedCallback();
        LookupCallback callback = (LookupCallback) approveBloks(session, model, 0, delegate);
        Object continuation = new Object();
        assertSame(delegate.result, callback.FWL(model.id, continuation));
        assertSame(delegate.result, callback.Fjv(new Object(), continuation));
        assertSame(delegate.result, callback.Ga1(new Object(), continuation));
        assertEquals(1, delegate.preflights);
        assertEquals(1, delegate.failures);
        assertEquals(1, delegate.successes);
        RuntimeException failure = new IllegalStateException("native callback failed");
        delegate.failure = failure;
        try {
            callback.Fjv(new Object(), continuation);
            fail("Expected the native exception");
        } catch (RuntimeException actual) { assertSame(failure, actual); }
    }

    @Test public void callbackNullAndNativeOffSemanticsRemainFailClosedAndStock() {
        assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 0, null));
        assertEquals(0, lookups);
        assertNull(dialog());
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, false);
        assertTrue(FollowRequestConfirm.allowBloks(session, model.id, 0, null));
        assertTrue(FollowRequestConfirm.allowUseCaseEvent(session, new Event(null, model)));
        assertEquals(0, effects);
    }

    private void runWorker(Runnable work) throws InterruptedException {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try { work.run(); } catch (Throwable t) { failure.set(t); }
        });
        worker.setDaemon(true);
        try {
            worker.start();
            worker.join(5000);
            assertFalse(worker.isAlive());
            if (failure.get() != null) throw new AssertionError(failure.get());
        } finally { worker.interrupt(); }
    }

    @Test public void workerBloksGateQueuesItsPromptOnMainBeforeAnyNativeLookup() throws Exception {
        runWorker(() -> assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 0, new Object())));
        assertNull(dialog());
        assertEquals(0, lookups);
        assertEquals(0, effects);
        idle();
        assertSame(Looper.getMainLooper(), dialogLooper);
        assertTrue(dialog().isShowing());
        assertEquals(0, lookups);
        approve();
        assertEquals(1, lookups);
        FollowRequestConfirm.acceptUser(session, delayedCallback, model, false);
        assertEquals(1, effects);
    }

    @Test public void mainPromptRechecksAccountAfterWorkerEntryAndCancelSendsNothing() throws Exception {
        runWorker(() -> assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 0, new Object())));
        active = new Object();
        idle();
        assertNull(dialog());
        assertEquals(0, lookups);
        active = session;
        runWorker(() -> assertFalse(FollowRequestConfirm.allowBloks(session, model.id, 0, new Object())));
        idle();
        cancel();
        assertEquals(0, lookups);
        assertEquals(0, effects);
    }

    @Test public void missingRowIdCannotRunTheNativeContinuation() {
        FollowRequestConfirm.bindClick(button, v -> effects++, session, null, model, false).onClick(button);
        assertNull(dialog());
        assertEquals(0, effects);
    }

    @Test public void unreadableActivityTargetIsRejectedBeforeDispatch() {
        assertFalse(FollowRequestConfirm.allowActivity(new Object[]{null, session, null, null}));
        assertEquals(0, effects);
        assertNull(dialog());
    }

    @Test public void delayedBloksRejectsAccountStateAndRequesterDrift() {
        for (int drift = 0; drift < 3; drift++) {
            state = 1;
            active = session;
            model.id = "requester-A";
            Object callback = new Object();
            FollowRequestConfirm.allowBloks(session, model.id, 0, callback);
            approve();
            if (drift == 0) active = new Object();
            if (drift == 1) state = 0;
            if (drift == 2) model.id = "requester-B";
            FollowRequestConfirm.acceptUser(session, delayedCallback, model, false);
            assertEquals(0, effects);
        }
    }
}
