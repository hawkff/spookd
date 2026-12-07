/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.confirm;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;

/** A fixed native unfollow operation and its already-selected outer delegate. */
public final class UnfollowClick {
    private static final ThreadLocal<UnfollowClick> running = new ThreadLocal<>();
    private final Object[] args;
    private final String target;
    private final Object status;
    private final Object privacy;
    private final Object callback;
    private boolean finalRead;
    private boolean disposition;

    private UnfollowClick(Object[] args, String target, Object status, Object privacy) {
        this.args = args.clone();
        this.target = target;
        this.status = status;
        this.privacy = privacy;
        this.callback = controllerCallback(args[2]);
    }

    // Filled with native readers and the guarded native call graph by the installer.
    public static String target(Object model) { return null; }
    public static Object[] relationship(Object session, Object model) { return null; }
    public static String controllerTarget(Object controller) { return null; }
    public static Object controllerCallback(Object controller) { return null; }
    public static Object capturedCallback() { return running.get().callback; }
    public static void dispatch(Object[] args) {}
    public static void dispatchTail(Object tail, int route) {}

    public static boolean hold(Object[] args, Object tail, int route) {
        if (!Pref.confirmUnfollow()) return false;
        try {
            return holdChecked(args, tail, route);
        } catch (Throwable t) {
            Logger.printException(() -> "Unfollow confirmation unavailable", t);
            CapturedAccountAction.notDone();
            return true;
        }
    }

    private static boolean holdChecked(Object[] args, Object tail, int route) {
        Object[] relationship = relationship(args[1], args[3]);
        String action = ActionConfirm.unfollowAction(enumName(relationship[0]), enumName(relationship[1]));
        if (action == null) return false;
        String target = target(args[3]);
        UnfollowClick click = new UnfollowClick(args, target, relationship[0], relationship[1]);
        CapturedAccountAction.ask(null, action, args[1], target, click::current, () -> {
            UnfollowClick previous = running.get();
            running.set(click);
            try {
                dispatch(click.args);
                if (!click.disposition) throw new IllegalStateException("Unfollow was not dispatched");
                dispatchTail(tail, route);
            } finally { running.set(previous); }
        });
        return true;
    }

    private boolean current() {
        if (!Pref.confirmUnfollow() || CapturedAccountAction.currentSession() != args[1]
                || target == null || !target.equals(target(args[3]))) return false;
        Object[] relationship = relationship(args[1], args[3]);
        return relationship[0] == status && relationship[1] == privacy;
    }

    public static void checkRelationship(Object controller, Object session, Object model, String target,
                                         Object status, Object privacy) {
        UnfollowClick click = running.get();
        if (click == null || click.args[2] != controller || click.args[1] != session || click.args[3] != model
                || !click.matches(session, target, status, privacy)) {
            throw new IllegalStateException("Unfollow relationship changed");
        }
    }

    private boolean matches(Object session, String target, Object status, Object privacy) {
        return !disposition && args[1] == session && this.target.equals(target)
                && this.status == status && this.privacy == privacy && current();
    }

    public static void checkFinalRelationship(Object session, String resolvedTarget, String userId,
                                              String actionUserId, Object status, Object privacy) {
        UnfollowClick click = running.get();
        if (click == null || !click.target.equals(userId) || !click.target.equals(actionUserId)
                || !click.matches(session, resolvedTarget, status, privacy)) {
            throw new IllegalStateException("Unfollow target changed");
        }
        click.finalRead = true;
    }

    public static void checkOperation(Object operation) {
        UnfollowClick click = running.get();
        String expected = click != null && "FOLLOWSTATUSREQUESTED".equals(enumName(click.status))
                ? "UserActionCancelRequest" : "UserActionUnfollow";
        if (click == null || !click.finalRead || click.disposition || !click.current()
                || !expected.equals(enumName(operation))) throw new IllegalStateException("Unfollow action changed");
        click.disposition = true;
    }

    public static boolean renderAllowed(Object controller) {
        UnfollowClick click = running.get();
        return click != null && click.args[2] == controller && click.target.equals(controllerTarget(controller));
    }

    private static String enumName(Object value) { return value instanceof Enum ? ((Enum<?>) value).name() : null; }
}
