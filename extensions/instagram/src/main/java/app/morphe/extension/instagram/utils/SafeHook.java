/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.utils;

import app.morphe.extension.shared.Logger;

/** Keeps failures in spookd's code out of the Instagram code that calls it, since they would crash the app. */
public final class SafeHook {
    private SafeHook() {
    }

    public interface Decision {
        boolean get() throws Throwable;
    }

    /** The decision, or {@code fallback} after logging {@code message} when it fails. */
    public static boolean decide(String message, boolean fallback, Decision decision) {
        try {
            return decision.get();
        } catch (Throwable t) {
            logFailure(message, t);
            return fallback;
        }
    }

    /** Never throws, not even when logging itself fails. */
    public static void logFailure(String message, Throwable t) {
        try {
            Logger.printException(() -> message, t);
        } catch (Throwable ignored) {
        }
    }

    /** Logs the message and the type of the failure, without the failure's own message or trace. */
    public static void logFailureType(String message, Throwable t) {
        String type = t.getClass().getSimpleName();
        Logger.printException(() -> message + ": " + type);
    }
}
