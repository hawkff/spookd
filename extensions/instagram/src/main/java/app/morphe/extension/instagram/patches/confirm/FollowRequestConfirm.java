/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.confirm;

import android.view.View;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.WeakHashMap;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;

/** Holds native follow-request continuations before their optimistic work. */
public final class FollowRequestConfirm {
    private static final ThreadLocal<Permit> running = new ThreadLocal<>();
    private static final ThreadLocal<DeleteOperation> runningDelete = new ThreadLocal<>();
    private static final WeakHashMap<Object, Permit> services = new WeakHashMap<>();
    private static final WeakHashMap<Object, DeleteOperation> deleteOperations = new WeakHashMap<>();
    private static final WeakHashMap<Object, NativeAccept> nativeAccepts = new WeakHashMap<>();
    private static final HashMap<AcceptTarget, Permit> acceptTargets = new HashMap<>();

    private FollowRequestConfirm() {}

    // Filled with native readers and dispatchers by the installer.
    public static int requestState(Object session, String target) { return 0; }
    public static String legacyTarget(Object model) { return null; }
    public static String activityTarget(Object[] args) { return null; }
    public static void dispatchActivity(Object[] args) {}
    public static void dispatchBloks(Object session, String target, int argument, Object callback) {}
    public static Class<?> bloksCallbackType() { return null; }
    public static Object controllerSession(Object controller) { return null; }
    public static String userId(Object user) { return null; }
    public static boolean userPending(Object user) { return false; }
    public static void dispatchUser(Object controller, Object callback, Object user, boolean last) {}
    public static Object callbackSession(Object callback) { return null; }
    public static void dispatchCallback(Object callback, Object user) {}
    public static Object useCaseSession(Object useCase) { return null; }
    public static Object eventUser(Object event) { return null; }
    public static Object eventCallback(Object event) { return null; }
    public static String modelTarget(Object model) { return null; }
    public static String callbackModelTarget(Object model) { return null; }
    public static void dispatchLegacyDelete(Object user, Object controller, int position) {}

    /** The native continuation retains this per-lookup marker, never the reusable delegate as a map key. */
    private static final class BloksOperation implements InvocationHandler {
        final Object callback;
        final Permit permit;
        BloksOperation(Object callback, Permit permit) { this.callback = callback; this.permit = permit; }
        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(method.getName())) return proxy == args[0];
                if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            }
            try { return method.invoke(callback, args); }
            catch (InvocationTargetException failure) { throw failure.getCause(); }
        }
    }

    private static Permit bloksPermit(Object callback) {
        if (callback == null || !Proxy.isProxyClass(callback.getClass())) return null;
        InvocationHandler operation = Proxy.getInvocationHandler(callback);
        return operation instanceof BloksOperation ? ((BloksOperation) operation).permit : null;
    }

    private static final class AcceptTarget {
        final Object session;
        final String id;
        AcceptTarget(Object session, String id) { this.session = session; this.id = id; }
        @Override public boolean equals(Object other) {
            if (!(other instanceof AcceptTarget)) return false;
            AcceptTarget target = (AcceptTarget) other;
            return session == target.session && java.util.Objects.equals(id, target.id);
        }
        @Override public int hashCode() { return System.identityHashCode(session) ^ java.util.Objects.hashCode(id); }
    }

    private static final class DeleteOperation {
        final Permit permit;
        boolean attempted;
        boolean started;
        boolean finished;
        boolean callbackUsed;
        DeleteOperation(Permit permit) { this.permit = permit; }
    }

    private static final class NativeAccept {
        final Object session;
        final String target;
        NativeAccept(Object session, String target) { this.session = session; this.target = target; }
        boolean matches(Object session, String target) { return this.session == session && this.target != null && this.target.equals(target); }
    }

    private static final class Permit {
        final Object session;
        final String target;
        boolean delivered;
        boolean serviceUsed;
        boolean deleting;
        boolean accepting;
        boolean acceptBound;
        boolean deleteClaimed;
        boolean list;
        boolean delete;
        Object user;
        Permit(Object session, String target) { this.session = session; this.target = target; }
        boolean matchesStarted(Object session, String target) {
            return this.session == session && this.target.equals(target)
                    && CapturedAccountAction.currentSession() == session && Pref.confirmFollowRequest()
                    && (user == null || target.equals(userId(user)));
        }
        boolean matchesDelete(Object session, String target) {
            return deleting && matchesStarted(session, target);
        }
        boolean matches(Object session, String target) {
            return this.session == session && this.target != null && this.target.equals(target)
                    && CapturedAccountAction.currentSession() == session && Pref.confirmFollowRequest()
                    && requestState(session, target) != 0
                    && (user == null || (target.equals(userId(user)) && userPending(user)));
        }
    }

    private static void run(Permit permit, Runnable dispatch) {
        if (!permit.matches(permit.session, permit.target)) throw new IllegalStateException("Follow request changed");
        Permit previous = running.get();
        if (permit.list && !permit.delete && previous != permit) {
            synchronized (services) { acceptTargets.put(new AcceptTarget(permit.session, permit.target), permit); }
        }
        running.set(permit);
        boolean completed = false;
        try {
            dispatch.run();
            completed = true;
        } finally {
            running.set(previous);
            if (!completed) {
                synchronized (services) { acceptTargets.remove(new AcceptTarget(permit.session, permit.target), permit); }
            }
        }
    }

    public static View.OnClickListener bindClick(View button, View.OnClickListener listener,
                                                 Object session, String target, Object user, boolean delete) {
        return clicked -> {
            if (!Pref.confirmFollowRequest()) { listener.onClick(clicked); return; }
            Permit permit = new Permit(session, target);
            permit.list = true;
            permit.delete = delete;
            permit.user = user;
            CapturedAccountAction.ask(button, delete ? "follow_request_delete" : "follow_request", session, target,
                    () -> permit.matches(session, target), () -> run(permit, () -> listener.onClick(clicked)));
        };
    }

    /** The complete Activity dispatch is held, not just its eventual network call. */
    public static boolean allowActivity(Object[] args) {
        if (!Pref.confirmFollowRequest()) return true;
        try { return allowActivityChecked(args); }
        catch (Throwable t) {
            Logger.printException(() -> "Follow request confirmation unavailable", t);
            CapturedAccountAction.notDone();
            return false;
        }
    }

    private static boolean allowActivityChecked(Object[] args) {
        String target = activityTarget(args);
        if (target == null) return true;
        Object[] captured = args.clone();
        Permit permit = new Permit(captured[1], target);
        Permit current = running.get();
        if (current != null) return current.matches(captured[1], target);
        CapturedAccountAction.ask(null, "follow_request", permit.session, target,
                () -> permit.matches(permit.session, target) && target.equals(activityTarget(captured)),
                () -> run(permit, () -> dispatchActivity(captured)));
        return false;
    }

    public static boolean allowActivityUser(Object user) {
        Permit permit = running.get();
        if (!Pref.confirmFollowRequest() && permit == null) return true;
        if (permit != null && permit.matches(permit.session, userId(user)) && userPending(user)) {
            permit.user = user;
            return true;
        }
        CapturedAccountAction.notDone();
        return false;
    }

    public static boolean allowLegacy(Object[] refs, boolean last, Class<?> owner, String name) {
        if (!Pref.confirmFollowRequest() && running.get() == null) return true;
        try { return allowLegacyChecked(refs, last, owner, name); }
        catch (Throwable t) {
            Logger.printException(() -> "Follow request confirmation unavailable", t);
            CapturedAccountAction.notDone();
            return false;
        }
    }

    private static boolean allowLegacyChecked(Object[] refs, boolean last, Class<?> owner, String name) {
        String target = legacyTarget(refs[4]);
        Permit current = running.get();
        if (current != null) {
            if (!current.matches(refs[2], target)) return false;
            synchronized (services) {
                services.put(refs[3], current);
                acceptTargets.remove(new AcceptTarget(current.session, current.target), current);
            }
            return true;
        }
        Object[] captured = refs.clone();
        Permit permit = new Permit(captured[2], target);
        CapturedAccountAction.ask(null, "follow_request", permit.session, target,
                () -> permit.matches(permit.session, target) && target.equals(legacyTarget(captured[4])),
                () -> run(permit, () -> {
                    try {
                        for (Method method : owner.getDeclaredMethods()) {
                            if (method.getName().equals(name) && method.getParameterTypes().length == 6) {
                                method.setAccessible(true);
                                method.invoke(null, captured[0], captured[1], captured[2], captured[3], captured[4], last);
                                return;
                            }
                        }
                        throw new NoSuchMethodException(name);
                    } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                }));
        return false;
    }

    /** The user callback is held before it updates cached request state. */
    public static boolean allowCallback(Object callback, Object user) {
        if (!Pref.confirmFollowRequest()) return true;
        try {
            Object session = callbackSession(callback);
            String target = userId(user);
            Permit current = running.get();
            if (current != null) return current.matches(session, target) && userPending(user);
            Permit permit = new Permit(session, target);
            permit.user = user;
            CapturedAccountAction.ask(null, "follow_request", session, target,
                    () -> permit.matches(session, target) && target.equals(userId(user)) && userPending(user),
                    () -> run(permit, () -> dispatchCallback(callback, user)));
        } catch (Throwable t) {
            Logger.printException(() -> "Follow request callback unavailable", t);
            CapturedAccountAction.notDone();
        }
        return false;
    }

    /** Holds the complete model callback, including its count and relationship-update tail. */
    public static boolean allowModelCallback(Object callback, Object model, Object session, Object user) {
        if (!Pref.confirmFollowRequest()) return true;
        try {
            String target = userId(user);
            Permit current = running.get();
            if (current != null) return current.matches(session, target)
                    && target.equals(callbackModelTarget(model)) && userPending(user);
            Permit permit = new Permit(session, target);
            permit.user = user;
            CapturedAccountAction.ask(null, "follow_request", session, target,
                    () -> permit.matches(session, target) && target.equals(callbackModelTarget(model)),
                    () -> run(permit, () -> dispatchCallback(callback, model)));
        } catch (Throwable t) {
            Logger.printException(() -> "Follow request model callback unavailable", t);
            CapturedAccountAction.notDone();
        }
        return false;
    }

    /** The evaluated opcode arguments are retained before lookup or event publication. */
    public static boolean allowBloks(Object session, String target, int argument, Object callback) {
        if (!Pref.confirmFollowRequest()) return true;
        try { return allowBloksChecked(session, target, argument, callback); }
        catch (Throwable t) {
            Logger.printException(() -> "Follow request confirmation unavailable", t);
            CapturedAccountAction.notDone();
            return false;
        }
    }

    private static boolean allowBloksChecked(Object session, String target, int argument, Object callback) {
        if (callback == null) {
            CapturedAccountAction.notDone();
            return false;
        }
        Permit permit = new Permit(session, target);
        CapturedAccountAction.ask(null, "follow_request", session, target, () -> permit.matches(session, target), () -> {
            Class<?> type = bloksCallbackType();
            Object operation = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                    new BloksOperation(callback, permit));
            run(permit, () -> dispatchBloks(session, target, argument, operation));
        });
        return false;
    }

    /** Delayed lookup must still deliver the approved requester to the original session. */
    public static void acceptUser(Object controller, Object callback, Object user, boolean last) {
        Permit permit = bloksPermit(callback);
        if (permit != null) {
            synchronized (permit) {
                if (permit.delivered) return;
                permit.delivered = true;
            }
        }
        if (permit == null) {
            if (Pref.confirmFollowRequest() && !userPending(user)) { CapturedAccountAction.notDone(); return; }
            dispatchUser(controller, callback, user, last);
            return;
        }
        if (!permit.matches(controllerSession(controller), userId(user)) || !userPending(user)) {
            CapturedAccountAction.notDone();
            return;
        }
        permit.user = user;
        run(permit, () -> dispatchUser(controller, callback, user, last));
    }

    /** The same delayed Accept event can be consumed by the Requests renderer instead of Activity. */
    public static boolean allowUseCaseEvent(Object useCase, Object event) {
        Permit permit = bloksPermit(eventCallback(event));
        if (permit == null && !Pref.confirmFollowRequest()) return true;
        if (permit != null) {
            synchronized (permit) {
                if (permit.delivered) return false;
                permit.delivered = true;
            }
            Object user = eventUser(event);
            Object session = useCaseSession(useCase);
            if (permit.matches(session, userId(user)) && userPending(user)) {
                permit.user = user;
                synchronized (services) { acceptTargets.put(new AcceptTarget(permit.session, permit.target), permit); }
                return true;
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }

    /** Carries an approved list ID into the callback of a coroutine launched by that list. */
    public static boolean bindServiceTarget(Object session, String target, Object model, Object callback) {
        synchronized (services) {
            Permit permit = acceptTargets.get(new AcceptTarget(session, target));
            if (permit == null && !Pref.confirmFollowRequest()) return true;
            if (permit != null && !permit.acceptBound && permit.matches(session, target)
                    && target.equals(legacyTarget(model)) && !services.containsKey(callback)) {
                permit.acceptBound = true;
                services.put(callback, permit);
                acceptTargets.remove(new AcceptTarget(session, target), permit);
                return true;
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }

    /** Capture the authorization before a native timer, review dialog or coroutine drops the click scope. */
    public static void captureDeleteContinuation(Object continuation) {
        synchronized (services) {
            DeleteOperation operation = runningDelete.get();
            if (operation == null) {
                Permit permit = running.get();
                if (permit == null || !permit.delete) return;
                operation = new DeleteOperation(permit);
            }
            if (!deleteOperations.containsKey(continuation)) deleteOperations.put(continuation, operation);
        }
    }

    public static void captureLegacyDeleteContinuation(Object continuation, int mode) {
        if (mode == 0x45) captureDeleteContinuation(continuation);
    }

    public static void inheritDeleteContinuation(Object origin, Object continuation) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(origin);
            if (operation != null && !deleteOperations.containsKey(continuation)) deleteOperations.put(continuation, operation);
        }
    }

    public static void startCapturedDelete(Object continuation) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(continuation);
            if (operation != null && operation.permit != null) {
                startDelete(continuation, operation.permit.session, operation.permit.target);
            }
        }
    }

    public static boolean continueDelete(Object continuation, Object session, String target) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(continuation);
            if (operation == null || operation.permit == null) return true;
            if (operation.started && !operation.finished && !operation.permit.serviceUsed
                    && operation.permit.matchesDelete(session, target)) return true;
            operation.finished = true;
        }
        CapturedAccountAction.notDone();
        return false;
    }

    public static void dispatchDeleteCallback(Object callback, Object user, Object controller, int position) {
        DeleteOperation operation;
        synchronized (services) {
            operation = deleteOperations.get(callback);
            if (operation != null && operation.permit != null) {
                if (operation.finished || operation.callbackUsed) return;
                operation.callbackUsed = true;
                if (!operation.permit.matches(operation.permit.session, userId(user))) {
                    operation.finished = true;
                    CapturedAccountAction.notDone();
                    return;
                }
            }
        }
        DeleteOperation previous = runningDelete.get();
        runningDelete.set(operation);
        try { dispatchLegacyDelete(user, controller, position); }
        finally { runningDelete.set(previous); }
    }

    public static boolean allowDeleteStart(Object useCase, String target, Object continuation, boolean responseOnly) {
        if (responseOnly) return true;
        return startDelete(continuation, useCaseSession(useCase), target);
    }

    /** Record even rejected/untagged invocations so a later lookup cannot change their provenance. */
    public static boolean startDelete(Object continuation, Object session, String target) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(continuation);
            if (operation == null) {
                operation = new DeleteOperation(null);
                deleteOperations.put(continuation, operation);
            }
            Permit permit = operation.permit;
            if (permit == null) return true;
            if (operation.finished || operation.attempted) return false;
            operation.attempted = true;
            operation.finished = true;
            if (!permit.deleteClaimed) {
                permit.deleteClaimed = true;
                if (permit.matches(session, target)) {
                    permit.deleting = true;
                    operation.started = true;
                    operation.finished = false;
                    return true;
                }
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }

    public static boolean bindDeleteModel(Object useCase, String target, Object model,
                                           Object continuation, Object callback) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(continuation);
            if (operation == null) operation = new DeleteOperation(null);
            DeleteOperation previous = deleteOperations.get(callback);
            if (previous != null && previous != operation) {
                operation.finished = true;
                CapturedAccountAction.notDone();
                return false;
            }
            deleteOperations.put(callback, operation);
            Permit permit = operation.permit;
            if (permit == null) return true;
            if (operation.started && !operation.finished && !permit.serviceUsed
                    && permit.matchesDelete(useCaseSession(useCase), target) && target.equals(modelTarget(model))) return true;
            operation.finished = true;
        }
        CapturedAccountAction.notDone();
        return false;
    }

    /** The callback/coroutine owns the authorization through both successful and rejected dispatch. */
    public static boolean allowDeleteService(Object continuation, Object session, String target, Object model) {
        synchronized (services) {
            DeleteOperation operation = deleteOperations.get(continuation);
            if (operation == null || operation.permit == null) return true;
            if (operation.finished) return false;
            operation.finished = true;
            Permit permit = operation.permit;
            if (operation.started && !permit.serviceUsed && permit.matchesDelete(session, target)
                    && (model == null || target.equals(modelTarget(model)))) {
                permit.serviceUsed = true;
                return true;
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }

    /** Preserve the independently owned native review continuation, not arbitrary utility callers. */
    public static void preserveNativeAccept(Object session, Object model, Object callback) {
        synchronized (services) {
            if (!services.containsKey(callback) && !nativeAccepts.containsKey(callback)) {
                nativeAccepts.put(callback, new NativeAccept(session, legacyTarget(model)));
            }
        }
    }

    public static boolean shouldCheckAccept(Object callback) {
        synchronized (services) { return Pref.confirmFollowRequest() || services.containsKey(callback) || nativeAccepts.containsKey(callback); }
    }

    /** Native preflight changes request state itself, so validate pending state before releasing it. */
    public static boolean startAccept(Object session, String target, Object callback) {
        synchronized (services) {
            Permit permit = services.get(callback);
            NativeAccept nativeAccept = nativeAccepts.get(callback);
            if (permit == null && nativeAccept != null) return nativeAccept.matches(session, target);
            if (permit == null && nativeAccept == null && !Pref.confirmFollowRequest()) return true;
            if (permit != null && !permit.delete && !permit.accepting && permit.matches(session, target)) {
                permit.accepting = true;
                return true;
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }

    /** Recheck after the native preflight callback, immediately before the accept service dispatch. */
    public static boolean allowService(Object session, String target, Object callback) {
        synchronized (services) {
            Permit permit = services.get(callback);
            NativeAccept nativeAccept = nativeAccepts.get(callback);
            if (permit == null && nativeAccept != null) return nativeAccept.matches(session, target);
            if (permit == null && nativeAccept == null && !Pref.confirmFollowRequest()) return true;
            if (permit != null && permit.accepting && !permit.serviceUsed && permit.matchesStarted(session, target)) {
                permit.serviceUsed = true;
                return true;
            }
        }
        CapturedAccountAction.notDone();
        return false;
    }
}
