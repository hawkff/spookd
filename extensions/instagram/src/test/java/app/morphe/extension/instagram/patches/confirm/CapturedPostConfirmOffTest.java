package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class CapturedPostConfirmOffTest {
    private Class<?> utils;
    private Object savedContext;
    private Object savedFeaturesOff;
    private Boolean savedLike;
    private Boolean savedRepost;
    private boolean contextChanged;
    private boolean featuresOffChanged;

    public static final class Core {
        static int dispatch;
        static Object[] sent;
        public static void A00(Object state, Object graph, Core handler,
                               String parent, String undo, String extra, int position) {
            dispatch++;
            sent = new Object[] {state, graph, handler, parent, undo, extra, position};
        }
    }

    @Before
    public void settings() throws Exception {
        utils = Class.forName("app.morphe.extension.shared.Utils");
        savedContext = ReflectionHelpers.getStaticField(utils, "context");
        savedFeaturesOff = ReflectionHelpers.getStaticField(SafeStartup.class, "featuresOff");
        ReflectionHelpers.setStaticField(utils, "context", RuntimeEnvironment.getApplication());
        contextChanged = true;
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", false);
        featuresOffChanged = true;
        savedLike = SharedPref.getBooleanPref(Settings.CONFIRM_LIKE);
        savedRepost = SharedPref.getBooleanPref(Settings.CONFIRM_REPOST);
        SharedPref.setBooleanPref(Settings.CONFIRM_LIKE.key, false);
        SharedPref.setBooleanPref(Settings.CONFIRM_REPOST.key, false);
        Pref.invalidateCaches();
        Core.dispatch = 0;
        Core.sent = null;
    }

    @After
    public void restoreSettings() {
        try {
            if (savedLike != null) SharedPref.setBooleanPref(Settings.CONFIRM_LIKE.key, savedLike);
            if (savedRepost != null) SharedPref.setBooleanPref(Settings.CONFIRM_REPOST.key, savedRepost);
        } finally {
            try {
                Pref.invalidateCaches();
            } finally {
                try {
                    if (featuresOffChanged) ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", savedFeaturesOff);
                } finally {
                    if (contextChanged) ReflectionHelpers.setStaticField(utils, "context", savedContext);
                }
            }
        }
    }

    @Test
    public void offFeedGoesStraightThroughWithoutReadingAnyNativeState() {
        assertTrue(ActionConfirm.allowCapturedFeedLike(null));
    }

    @Test
    public void offRepostKeepsItsOptimisticCallbackAtTheNativeSiteAndDispatchesOriginalArgumentsOnce() {
        assertFalse(ActionConfirm.deferRepostOptimistic(null));
        Object[] refs = {new Object(), new Object(), new Core(), "parent", null, "extra"};
        Object[] expected = refs.clone();
        ActionConfirm.performCapturedRepost(refs, 8, new Object());
        assertEquals(1, Core.dispatch);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], Core.sent[i]);
        assertEquals(8, Core.sent[6]);
    }

    @Test
    public void undoRepostIsNeverHeldEvenWithConfirmationEnabled() {
        SharedPref.setBooleanPref(Settings.CONFIRM_REPOST.key, true);
        Pref.invalidateCaches();
        assertTrue(ActionConfirm.deferRepostOptimistic(null));
        assertFalse(ActionConfirm.deferRepostOptimistic("undo-id"));
        // Leave the trailing string null so the old undo slot cannot accidentally pass this test.
        Object[] refs = {new Object(), new Object(), new Core(), "parent", "undo-id", null};
        ActionConfirm.performCapturedRepost(refs, 3, new Object());
        assertEquals(1, Core.dispatch);
        assertEquals("undo-id", Core.sent[4]);
    }

    @Test
    public void safeStartupKeepsBothActionsNative() {
        SharedPref.setBooleanPref(Settings.CONFIRM_LIKE.key, true);
        SharedPref.setBooleanPref(Settings.CONFIRM_REPOST.key, true);
        Pref.invalidateCaches();
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", true);
        assertTrue(ActionConfirm.allowCapturedFeedLike(null));
        assertFalse(ActionConfirm.deferRepostOptimistic(null));
    }
}
