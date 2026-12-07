package app.morphe.extension.instagram.patches.confirm;

import android.app.AlertDialog;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        CapturedAccountActionTestSupport.AccountReader.class, CapturedAccountActionTestSupport.CurrentActivity.class,
        CapturedAccountActionTestSupport.PlatformDialogStyle.class, CapturedAccountActionTestSupport.Strings.class,
        UnfollowClickTest.NativeUnfollow.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class UnfollowClickTest extends CapturedAccountActionTestSupport {
    enum Status { FOLLOWSTATUSFOLLOWING, FOLLOWSTATUSREQUESTED, FOLLOWSTATUSNOTFOLLOWING }
    enum Privacy { PrivacyStatusPublic, PrivacyStatusPrivate }
    enum Operation { UserActionUnfollow, UserActionCancelRequest, Other }
    static class Model { String id = "target-A"; }
    static class Controller { String bound = "target-A"; Runnable callback; }
    static class Tail { int calls; int route; }
    static Status status;
    static Privacy privacy;
    static Operation operation;
    static String userId;
    static String actionId;
    static int effects;
    static int renders;
    static String effectTarget;
    static boolean driftAfterCallback;
    final Controller controller = new Controller();
    final Model model = new Model();
    final Tail tail = new Tail();
    Object[] args;

    @Implements(value = UnfollowClick.class, isInAndroidSdk = false)
    public static class NativeUnfollow {
        @Implementation protected static String target(Object model) { return ((Model) model).id; }
        @Implementation protected static Object[] relationship(Object session, Object model) {
            return new Object[]{status, privacy};
        }
        @Implementation protected static String controllerTarget(Object controller) { return ((Controller) controller).bound; }
        @Implementation protected static Object controllerCallback(Object controller) { return ((Controller) controller).callback; }
        @Implementation protected static void dispatch(Object[] args) {
            Runnable callback = (Runnable) UnfollowClick.capturedCallback();
            if (callback != null) callback.run();
            if (driftAfterCallback) status = Status.FOLLOWSTATUSNOTFOLLOWING;
            String target = ((Model) args[3]).id;
            UnfollowClick.checkRelationship(args[2], args[1], args[3], target, status, privacy);
            UnfollowClick.checkFinalRelationship(args[1], target, userId, actionId, status, privacy);
            UnfollowClick.checkOperation(operation);
            effects++;
            effectTarget = target;
            if (UnfollowClick.renderAllowed(args[2])) renders++;
        }
        @Implementation protected static void dispatchTail(Object tail, int route) {
            if (tail != null) {
                ((Tail) tail).calls++;
                ((Tail) tail).route = route;
            }
        }
    }

    @Before public void resetNativeUnfollow() {
        status = Status.FOLLOWSTATUSFOLLOWING;
        privacy = Privacy.PrivacyStatusPublic;
        operation = Operation.UserActionUnfollow;
        userId = actionId = "target-A";
        effects = renders = 0;
        effectTarget = null;
        driftAfterCallback = false;
        args = new Object[]{new Object(), session, controller, model};
    }

    @Test public void disabledUnfollowAndPrivateNativeConfirmationAreNotHeld() {
        SharedPref.setBooleanPref(Settings.CONFIRM_UNFOLLOW.key, false);
        assertFalse(UnfollowClick.hold(args, tail, 1));
        SharedPref.setBooleanPref(Settings.CONFIRM_UNFOLLOW.key, true);
        privacy = Privacy.PrivacyStatusPrivate;
        assertFalse(UnfollowClick.hold(args, tail, 1));
        status = Status.FOLLOWSTATUSNOTFOLLOWING;
        assertFalse(UnfollowClick.hold(args, tail, 1));
        assertNull(dialog());
    }

    @Test public void cancelAllFourRoutesBeforeNativeCallbackEffectOrDelegate() {
        int[] callbacks = {0};
        controller.callback = () -> callbacks[0]++;
        for (int route = 1; route <= 4; route++) {
            assertTrue(UnfollowClick.hold(args, tail, route));
            assertEquals(0, effects);
            assertEquals(0, tail.calls);
            cancel();
        }
        assertEquals(0, callbacks[0]);
        assertEquals(0, effects);
        assertEquals(0, renders);
        assertEquals(0, tail.calls);
    }

    @Test public void eachApprovedRouteRunsItsCapturedOperationAndTailOnce() {
        for (int route = 1; route <= 4; route++) {
            assertTrue(UnfollowClick.hold(args, tail, route));
            AlertDialog held = dialog();
            held.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            held.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            idle();
            assertEquals(route, effects);
            assertEquals(route, tail.calls);
            assertEquals(route, tail.route);
        }
    }

    @Test public void withdrawalUsesCancelRequestNotUnfollow() {
        status = Status.FOLLOWSTATUSREQUESTED;
        operation = Operation.UserActionCancelRequest;
        assertTrue(UnfollowClick.hold(args, tail, 4));
        approve();
        assertEquals(1, effects);
    }

    @Test public void accountAndRelationshipDriftRejectBeforeCallback() {
        int[] callbacks = {0};
        controller.callback = () -> callbacks[0]++;
        assertTrue(UnfollowClick.hold(args, tail, 1));
        active = new Object();
        approve();
        assertEquals(0, effects);
        assertEquals(0, callbacks[0]);
        active = session;
        assertTrue(UnfollowClick.hold(args, tail, 1));
        status = Status.FOLLOWSTATUSREQUESTED;
        approve();
        assertEquals(0, effects);
        assertEquals(0, callbacks[0]);
    }

    @Test public void callbackRelationshipChangeAndWrongFinalActionReleaseNoTail() {
        assertTrue(UnfollowClick.hold(args, tail, 1));
        driftAfterCallback = true;
        approve();
        assertEquals(0, effects);
        driftAfterCallback = false;
        status = Status.FOLLOWSTATUSFOLLOWING;
        assertTrue(UnfollowClick.hold(args, tail, 1));
        operation = Operation.UserActionCancelRequest;
        approve();
        assertEquals(0, effects);
        assertEquals(0, tail.calls);
    }

    @Test public void fixedTargetCallbackAndDelegateSurviveControllerRebind() {
        int[] captured = {0};
        controller.callback = () -> captured[0]++;
        assertTrue(UnfollowClick.hold(args, tail, 2));
        TextView message = dialog().findViewById(android.R.id.message);
        assertEquals("Account: account-A\nTarget: target-A", message.getText().toString());
        controller.bound = "target-B";
        controller.callback = () -> fail("Rebound callback must not run");
        args[3] = new Model();
        ((Model) args[3]).id = "target-B";
        approve();
        assertEquals(1, effects);
        assertEquals("target-A", effectTarget);
        assertEquals(1, captured[0]);
        assertEquals(1, tail.calls);
        assertEquals(0, renders);
    }

    @Test public void actualAndActionUserIdsMustBothMatchTheCapturedTarget() {
        for (boolean action : new boolean[]{false, true}) {
            assertTrue(UnfollowClick.hold(args, tail, 3));
            if (action) actionId = "target-B"; else userId = "target-B";
            approve();
            assertEquals(0, effects);
            assertEquals(0, tail.calls);
            userId = actionId = "target-A";
        }
    }

    @Test public void mutableTargetGraphCannotChangeTheApprovedAccount() {
        assertTrue(UnfollowClick.hold(args, tail, 4));
        model.id = "target-B";
        approve();
        assertEquals(0, effects);
        assertEquals(0, tail.calls);
    }
}
