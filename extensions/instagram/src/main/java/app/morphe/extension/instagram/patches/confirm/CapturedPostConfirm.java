/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** A delayed post action keeps its target, not its former row or button binding. */
final class CapturedPostConfirm {
    private static final ThreadLocal<Pending> activeDispatch = new ThreadLocal<>();
    private static final ThreadLocal<Object[]> feedState = new ThreadLocal<>();
    private static final ThreadLocal<Object> repostRequest = new ThreadLocal<>();
    private static final ThreadLocal<View> feedAccessibility = new ThreadLocal<>();

    private CapturedPostConfirm() { }

    static void requireStillValid(Object target) {
        Pending pending = activeDispatch.get();
        if (pending != null && pending.target == target && !pending.valid.getAsBoolean()) {
            throw new IllegalStateException("Captured post action changed before dispatch");
        }
    }

    static void stageAccessibility(Object event) {
        feedAccessibility.remove();
        try {
            feedAccessibility.set((View) invoke(event.getClass(), "A00", event));
        } catch (ReflectiveOperationException e) {
            Logger.printException(() -> "Feed accessibility anchor unavailable", e);
        }
    }

    static void clearAccessibility() {
        feedAccessibility.remove();
    }

    static Object feedState(Object original) {
        Object[] captured = feedState.get();
        return captured == null || captured[0] != original ? original : captured[1];
    }

    static Object takeRepostRequest() {
        Object captured = repostRequest.get();
        repostRequest.remove();
        return captured;
    }

    static boolean allowFeedLike(Object[] incoming) {
        if (!Pref.confirmLike()) return true;
        try {
            Object[] refs = incoming.clone();
            Object session = field(refs[0], "A03");
            Object media = field(refs[2], "A07");
            if (liked(session, media)) return true;
            if (feedActionSession(refs[3]) != session) return blocked();
            String parent = postId(media);
            String account = accountId(session);
            if (!currentAccount(session, account) || parent.isEmpty()) return blocked();
            Object originalState = field(refs[2], "A08");
            Object state = copyFeedState(originalState);
            View accessible = feedAccessibility.get();
            Pending pending = new Pending(media, () -> checked(() -> Pref.confirmLike()
                    && currentAccount(session, account) && feedActionSession(refs[3]) == session
                    && parent.equals(postId(media)) && !liked(session, media)), null, () -> {
                feedState.set(new Object[] {originalState, state});
                try {
                    Object[] args = Arrays.copyOfRange(refs, 1, refs.length + 1);
                    args[args.length - 1] = state;
                    invokeUnchecked(refs[0].getClass(), "spookdFeedLikeTail", refs[0], args);
                    if (accessible != null) accessible.announceForAccessibility(accessible.getContext().getString(0x7f135054));
                } finally {
                    feedState.remove();
                }
            });
            String target = String.format(str("spookd_confirm_captured_post"), account, parent);
            if (!ActionConfirm.askCapturedPost(ActionConfirm.LIKE, str("spookd_confirm_like_title"), target, pending)) blocked();
        } catch (Throwable t) {
            Logger.printException(() -> "Captured feed like failed", t);
            blocked();
        }
        return false;
    }

    static boolean deferRepostOptimistic(String undoId) {
        return undoId == null && Pref.confirmRepost();
    }

    static void performRepost(Object[] incoming, int last, Object optimistic) {
        Object[] refs = incoming.clone();
        Object[] args = Arrays.copyOf(refs, refs.length + 1);
        args[refs.length] = last;
        Class<?> owner = refs[3].getClass();
        if (refs[5] != null || !Pref.confirmRepost()) {
            invokeUnchecked(owner, "A00", null, args);
            return;
        }
        try {
            Object session = field(refs[3], "A07");
            String account = accountId(session);
            if (!currentAccount(session, account)) { blocked(); return; }
            // Capture the parent, selected child and carousel index before any local change.
            Object request = invoke(owner, "spookdPrepareRepost", null, args);
            String parent = (String) field(request, "A09");
            String child = (String) field(request, "A06");
            Integer index = (Integer) field(request, "A03");
            if (parent == null || parent.isEmpty() || !plainRepost(session, parent)) { blocked(); return; }
            Pending pending = new Pending(request, () -> checked(() -> Pref.confirmRepost()
                    && currentAccount(session, account) && plainRepost(session, parent)),
                    () -> invokeUnchecked(optimistic.getClass(), "invoke", optimistic), () -> {
                repostRequest.set(request);
                try {
                    invokeUnchecked(owner, "A00", null, args);
                } finally {
                    repostRequest.remove();
                }
            });
            String target = String.format(str("spookd_confirm_captured_post"), account, parent);
            if (child != null) target += "\n" + String.format(str("spookd_confirm_captured_carousel"), child, index);
            if (!ActionConfirm.askCapturedPost(ActionConfirm.REPOST, str("spookd_confirm_repost_title"), target, pending)) blocked();
        } catch (Throwable t) {
            Logger.printException(() -> "Captured repost failed", t);
            blocked();
        }
    }

    private static Object feedActionSession(Object handler) throws ReflectiveOperationException {
        if ("X.04p2".equals(handler.getClass().getName())) {
            Object session = field(handler, "A00");
            return session == feedActionSession(field(handler, "A02")) ? session : null;
        }
        if (!"X.04p1".equals(handler.getClass().getName())) throw new IllegalArgumentException("Unknown feed action handler");
        return field(handler, "A01");
    }

    private static boolean liked(Object session, Object media) throws ReflectiveOperationException {
        Object repository = invoke(Class.forName("X.02pi"), "A01", null, session);
        Object key = invoke(Class.forName("X.08Ng"), "A00", null, media);
        return Boolean.TRUE.equals(invoke(repository.getClass(), "A0T", repository, key));
    }

    private static boolean plainRepost(Object session, String parent) throws ReflectiveOperationException {
        if (!Boolean.FALSE.equals(invoke(Class.forName("X.02xs"), "A1P", null, session))) return false;
        Object status = invoke(Class.forName("X.0XO0"), "A00", null, session, parent);
        Object pending = invoke(Class.forName("X.063k"), "A00", null, session);
        Object entries = field(pending, "A01");
        Map<?, ?> operations = (Map<?, ?>) invoke(entries.getClass(), "getValue", entries);
        return status instanceof Enum && "NOT_REPOSTED".equals(((Enum<?>) status).name())
                && invoke(Class.forName("X.0CrU"), "A00", null, session, parent) == null
                && !operations.containsKey(parent);
    }

    private static String postId(Object media) throws ReflectiveOperationException {
        return (String) invoke(media.getClass(), "getId", media);
    }

    private static String accountId(Object session) throws ReflectiveOperationException {
        return (String) invoke(session.getClass(), "getUserId", session);
    }

    private static boolean currentAccount(Object session, String account) throws ReflectiveOperationException {
        Object manager = invoke(Class.forName("X.02aY"), "A00", null);
        Object current = invoke(manager.getClass(), "A07", manager);
        return currentAccount(session, account, current);
    }

    static boolean currentAccount(Object session, String account, Object current) throws ReflectiveOperationException {
        return session != null && session == current && account != null && !account.isEmpty()
                && account.equals(accountId(session))
                && Boolean.FALSE.equals(invoke(session.getClass(), "isStopped", session));
    }

    static Object copyFeedState(Object original) throws ReflectiveOperationException {
        Object copy = original.getClass().getConstructor().newInstance();
        for (Field field : original.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            field.set(copy, field.get(original));
        }
        return copy;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    private static Object invoke(Class<?> owner, String name, Object receiver, Object... args) throws ReflectiveOperationException {
        Method found = null;
        for (Method method : owner.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterTypes().length != args.length) continue;
            Class<?>[] types = method.getParameterTypes();
            boolean matches = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i] == null ? types[i].isPrimitive() :
                        !(types[i].isInstance(args[i]) || types[i] == int.class && args[i] instanceof Integer)) {
                    matches = false;
                    break;
                }
            }
            if (!matches) continue;
            if (found != null) throw new NoSuchMethodException("Ambiguous post continuation: " + name);
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(owner.getName() + "." + name);
        found.setAccessible(true);
        return found.invoke(receiver, args);
    }

    private static void invokeUnchecked(Class<?> owner, String name, Object receiver, Object... args) {
        try {
            invoke(owner, name, receiver, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Post continuation failed", e);
        }
    }

    private interface StateCheck { boolean valid() throws ReflectiveOperationException; }

    private static boolean checked(StateCheck check) {
        try {
            return check.valid();
        } catch (Throwable t) {
            Logger.printException(() -> "Captured post state unavailable", t);
            return false;
        }
    }

    private static boolean blocked() {
        Utils.showToastShort(str("spookd_confirm_not_done"));
        return false;
    }

    static final class Pending {
        private final AtomicBoolean consumed = new AtomicBoolean();
        private final Object target;
        private final BooleanSupplier valid;
        private final Runnable optimistic;
        private final Runnable continuation;

        Pending(BooleanSupplier valid, Runnable continuation) {
            this(null, valid, null, continuation);
        }

        Pending(Object target, BooleanSupplier valid, Runnable optimistic, Runnable continuation) {
            this.target = target;
            this.valid = valid;
            this.optimistic = optimistic;
            this.continuation = continuation;
        }

        boolean approve() {
            if (!consumed.compareAndSet(false, true) || !valid.getAsBoolean()) return false;
            Pending previous = activeDispatch.get();
            activeDispatch.set(this);
            try {
                if (optimistic != null) {
                    optimistic.run();
                    if (!valid.getAsBoolean()) return false;
                }
                continuation.run();
                return true;
            } finally {
                if (previous == null) activeDispatch.remove();
                else activeDispatch.set(previous);
            }
        }

        void cancel() {
            consumed.set(true);
        }
    }
}
