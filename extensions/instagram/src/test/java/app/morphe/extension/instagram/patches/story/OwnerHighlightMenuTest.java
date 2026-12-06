package app.morphe.extension.instagram.patches.story;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.SpannableString;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class OwnerHighlightMenuTest {
    @Test public void onlyOurEntryIsHandledAndTurningItOffBeforeClickLeavesTheClipboardAlone() throws Exception {
        Class<?> utils = Class.forName("app.morphe.extension.shared.Utils");
        Context context = RuntimeEnvironment.getApplication();
        Object oldContext = ReflectionHelpers.getStaticField(utils, "context");
        Object oldOff = ReflectionHelpers.getStaticField(SafeStartup.class, "featuresOff");
        boolean oldStatus = SettingsStatus.copyStoryLink;
        ReflectionHelpers.setStaticField(utils, "context", context);
        boolean oldPref = SharedPref.getBooleanPref(Settings.COPY_STORY_LINK);
        try {
            ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", false);
            SettingsStatus.copyStoryLink = true;
            ArrayList<CharSequence> items = new ArrayList<>();
            assertTrue(SharedPref.setBooleanPref(Settings.COPY_STORY_LINK.key, false));
            StoryLink.addOwnerHighlightMenuItem(items);
            assertTrue(items.isEmpty());
            assertTrue(SharedPref.setBooleanPref(Settings.COPY_STORY_LINK.key, true));
            StoryLink.addOwnerHighlightMenuItem(items);
            assertEquals(1, items.size());
            CharSequence entry = items.get(0);
            assertTrue(StoryLink.isOwnerHighlightMenuItem(entry));
            assertFalse(StoryLink.isOwnerHighlightMenuItem(entry.toString()));
            assertFalse(StoryLink.isOwnerHighlightMenuItem(new SpannableString(entry)));

            ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", true);
            StoryLink.addOwnerHighlightMenuItem(items);
            assertEquals(1, items.size());
            ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("", "original"));
            int[] dismissals = {0};
            int toasts = ShadowToast.shownToastCount();
            StoryLink.onOwnerHighlightMenuClick(null, ignored -> dismissals[0]++);
            assertEquals(toasts, ShadowToast.shownToastCount());
            assertEquals(1, dismissals[0]);
            assertEquals("original", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        } finally {
            SharedPref.setBooleanPref(Settings.COPY_STORY_LINK.key, oldPref);
            SettingsStatus.copyStoryLink = oldStatus;
            ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", oldOff);
            ReflectionHelpers.setStaticField(utils, "context", oldContext);
        }
    }
}
