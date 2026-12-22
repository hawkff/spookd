package app.morphe.extension.instagram.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SafeHookTest {
    @Test
    public void decisionWinsOverTheFallback() {
        assertTrue(SafeHook.decide("test", false, () -> true));
        assertFalse(SafeHook.decide("test", true, () -> false));
    }

    @Test
    public void failedDecisionKeepsTheFallback() {
        SafeHook.Decision broken = () -> {
            throw new NoSuchFieldError("missing");
        };
        assertTrue(SafeHook.decide("test", true, broken));
        assertFalse(SafeHook.decide("test", false, broken));
    }
}
