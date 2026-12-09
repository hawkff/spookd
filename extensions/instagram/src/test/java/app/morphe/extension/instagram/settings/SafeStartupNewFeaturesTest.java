package app.morphe.extension.instagram.settings;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.customise.emoji.EmojiFont;
import app.morphe.extension.instagram.utils.Pref;

/** Features merged from upstream stay off while Disable all or safe startup mode is on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class SafeStartupNewFeaturesTest {
    private Object savedFeaturesOff;
    private Object savedContext;
    private Object savedEmojiLoaded;

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Before
    public void featuresOff() throws Exception {
        savedFeaturesOff = field(SafeStartup.class, "featuresOff").get(null);
        savedContext = field(Class.forName("app.morphe.extension.shared.Utils"), "context").get(null);
        savedEmojiLoaded = field(EmojiFont.class, "loaded").get(null);
        field(Class.forName("app.morphe.extension.shared.Utils"), "context").set(null, RuntimeEnvironment.getApplication());
        SharedPref.setBooleanPref(Settings.PAUSE_REELS_WATCH_HISTORY.key, true);
        SharedPref.setBooleanPref(Settings.DISABLE_STORY_SWIPE_UP_REPLY.key, true);
        field(SafeStartup.class, "featuresOff").set(null, Boolean.FALSE);
        assertTrue(Pref.pauseReelsWatchHistory());
        assertTrue(Pref.disableStorySwipeUpReply());
        field(SafeStartup.class, "featuresOff").set(null, Boolean.TRUE);
        field(EmojiFont.class, "loaded").set(null, false);
    }

    @After
    public void restore() throws Exception {
        SharedPref.setBooleanPref(Settings.PAUSE_REELS_WATCH_HISTORY.key, false);
        SharedPref.setBooleanPref(Settings.DISABLE_STORY_SWIPE_UP_REPLY.key, false);
        field(EmojiFont.class, "loaded").set(null, savedEmojiLoaded);
        field(SafeStartup.class, "featuresOff").set(null, savedFeaturesOff);
        field(Class.forName("app.morphe.extension.shared.Utils"), "context").set(null, savedContext);
    }

    @Test
    public void storedTogglesReadOffInSafeStartup() {
        assertFalse(Pref.pauseReelsWatchHistory());
        assertFalse(Pref.disableStorySwipeUpReply());
    }

    @Test
    public void theEmojiFontIsNeitherLoadedNorAppliedInSafeStartup() throws Exception {
        String text = "lol \uD83D\uDE02";
        assertSame(text, EmojiFont.process(text));
        assertFalse((Boolean) field(EmojiFont.class, "loaded").get(null));
    }
}
