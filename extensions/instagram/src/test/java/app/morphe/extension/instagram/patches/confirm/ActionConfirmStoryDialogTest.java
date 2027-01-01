package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;

import java.util.Arrays;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = ActionConfirmStoryDialogTest.PlatformDialogStyle.class)
public class ActionConfirmStoryDialogTest {
    // The app supplies IGDS theme classes. Keep the platform dialog and its callbacks real.
    @Implements(value = InstagramPreferenceStyle.class, isInAndroidSdk = false)
    public static class PlatformDialogStyle {
        @Implementation
        protected static Context dialogContext(Context base) {
            return new ContextThemeWrapper(base, android.R.style.Theme_DeviceDefault_Light);
        }
    }

    private final Object component = new Object();
    private final Object presenter = new Object();
    private final Object session = new Object();
    private final Object displayedModel = new Object();
    private final Object displayedItem = new Object();
    private Object presenterItem = displayedItem;
    private Object displayedSource = displayedItem;
    private int nativeClicks;
    private View heart;
    private final View.OnClickListener click = new View.OnClickListener() {
        @Override public void onClick(View view) {
            if (ActionConfirm.allowStoryLikeClick(view, this, component, presenter, session,
                    displayedModel, presenterItem, displayedSource, false)) nativeClicks++;
        }
    };
    private Class<?> utils;
    private Object savedContext;
    private Object savedFeaturesOff;
    private boolean savedConfirmation;

    @Before
    public void attachHeartAndEnableConfirmation() throws Exception {
        utils = Class.forName("app.morphe.extension.shared.Utils");
        savedContext = ReflectionHelpers.getStaticField(utils, "context");
        savedFeaturesOff = ReflectionHelpers.getStaticField(SafeStartup.class, "featuresOff");
        ReflectionHelpers.setStaticField(utils, "context", RuntimeEnvironment.getApplication());
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", false);
        savedConfirmation = SharedPref.getBooleanPref(Settings.CONFIRM_STORY_LIKE);
        assertTrue(SharedPref.setBooleanPref(Settings.CONFIRM_STORY_LIKE.key, true));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        heart = new View(activity);
        activity.setContentView(heart);
        assertTrue(heart.isAttachedToWindow());
    }

    @After
    public void restoreSettings() {
        if (utils == null) return;
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        if (dialog != null) dialog.dismiss();
        shadowOf(Looper.getMainLooper()).idle();
        SharedPref.setBooleanPref(Settings.CONFIRM_STORY_LIKE.key, savedConfirmation);
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", savedFeaturesOff);
        ReflectionHelpers.setStaticField(utils, "context", savedContext);
    }

    @Implements(value = StoryReactionConfirm.class, isInAndroidSdk = false)
    public static class ReactionViewer {
        @Implementation
        protected static Object currentItemNative(Object handler) {
            return ((ActionConfirmStoryDialogTest) handler).presenterItem;
        }
    }

    @Test
    @Config(shadows = ReactionViewer.class)
    public void quickReactionApprovalRequiresTheOriginalStoryToStillBeCurrent() {
        Object[] refs = {this, null, heart, null, displayedItem, "🔥", ""};
        Runnable replay = () -> {
            if (StoryReactionConfirm.allow(refs, getClass(), "send")) nativeClicks++;
        };
        assertTrue(ActionConfirm.runConfirmed(this, Arrays.asList(refs[5], displayedItem), replay));
        presenterItem = new Object();
        assertFalse(ActionConfirm.runConfirmed(this, Arrays.asList(refs[5], displayedItem), replay));
        presenterItem = null;
        assertFalse(ActionConfirm.runConfirmed(this, Arrays.asList(refs[5], displayedItem), replay));
        assertEquals(1, nativeClicks);
    }

    @Test
    public void enablingConfirmationOnAnUntaggedStoryWaitsForANewModel() {
        assertTrue(SharedPref.setBooleanPref(Settings.CONFIRM_STORY_LIKE.key, false));
        displayedSource = null;
        click.onClick(heart);
        assertEquals(1, nativeClicks);
        assertNull(ShadowAlertDialog.getLatestAlertDialog());

        assertTrue(SharedPref.setBooleanPref(Settings.CONFIRM_STORY_LIKE.key, true));
        click.onClick(heart);
        assertEquals(1, nativeClicks);
        assertNull(ShadowAlertDialog.getLatestAlertDialog());

        displayedSource = presenterItem;
        click.onClick(heart);
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        assertEquals(1, nativeClicks);
    }

    @Test
    public void displayedStoryAAndPresenterStoryBAreRejectedAtTapAndApproval() {
        Object nextItem = new Object();
        presenterItem = nextItem;
        click.onClick(heart);
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        assertEquals(0, nativeClicks);

        presenterItem = displayedItem;
        click.onClick(heart);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        // B is current but its model has not reached the heart yet.
        presenterItem = nextItem;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, nativeClicks);
    }

    @Test
    public void dismissingTheStoryPromptDoesNotReplayAndTheNextTapCanAskAgain() {
        click.onClick(heart);
        AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(first.isShowing());
        first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(ReflectionHelpers.getStaticField(ActionConfirm.class, "storyLikePrompt"));
        assertEquals(0, nativeClicks);

        click.onClick(heart);
        AlertDialog second = ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(first, second);
        assertTrue(second.isShowing());
        second.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, nativeClicks);
    }
}
