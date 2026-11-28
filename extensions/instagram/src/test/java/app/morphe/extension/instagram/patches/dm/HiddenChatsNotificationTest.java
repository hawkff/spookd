package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class HiddenChatsNotificationTest {
    private static final String SAVED = "DirectThreadKey{mThreadId='chat', mPeople=[42]}";

    @Test
    public void aChatHiddenByAnotherThreadDuringThePendingLookupIsStillMutedOnce() {
        List<String> saved = new ArrayList<>();
        AtomicInteger done = new AtomicInteger();
        // The inbox converts the waited-for person while this notification looks them up, so this lookup finds nothing.
        Runnable racingConversion = () -> saved.add(SAVED);

        assertTrue(HiddenChats.muteIfHidden("'chat'", racingConversion, () -> saved, done::incrementAndGet));
        assertEquals(1, done.get());
    }

    @Test
    public void aChatHiddenBeforeTheLookupIsMutedAndOthersAreNot() {
        List<String> saved = new ArrayList<>();
        saved.add(SAVED);
        AtomicInteger done = new AtomicInteger();

        assertTrue(HiddenChats.muteIfHidden("'chat'", () -> { }, () -> saved, done::incrementAndGet));
        assertFalse(HiddenChats.muteIfHidden("'other'", () -> { }, () -> saved, done::incrementAndGet));
        assertEquals(1, done.get());
    }
}
