package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE, shadows = ActionConfirmStoryDialogTest.PlatformDialogStyle.class)
public class ExploreTabTest {
    private enum Tab { FEED, SEARCH }
    private Activity activity;
    private View grid;
    private boolean scrolled, keyboard, loading;
    private int searches, refreshes;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.exploreTab = true;
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        grid = new View(activity) {
            @Override public boolean canScrollVertically(int direction) { return direction == -1 && scrolled; }
            @Override public boolean hasWindowFocus() { return true; }
        };
        activity.setContentView(grid);
    }

    @After public void reset() {
        ExploreTab.onTabClick(activity, Tab.FEED, false);
        SettingsStatus.exploreTab = SettingsStatus.disableExplore = false;
        SharedPref.setStringPref(Settings.EXPLORE_TAB_TAP_ACTION.key, "default");
        SharedPref.setBooleanPref(Settings.EXPLORE_TAP_SEARCH_KEYBOARD.key, true);
        SharedPref.setBooleanPref(Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS.key, false);
        SharedPref.setBooleanPref(Settings.EXPLORE_CONFIRM_REFRESH.key, false);
        SharedPref.setBooleanPref(Settings.DISABLE_EXPLORE.key, false);
    }

    private void open() {
        keyboard = ExploreTab.showKeyboard();
        searches++;
    }

    private int retap(String mode) {
        SharedPref.setStringPref(Settings.EXPLORE_TAB_TAP_ACTION.key, mode);
        ExploreTab.onTabClick(activity, Tab.SEARCH, true);
        int result = ExploreTab.onRetap(grid, this, "open");
        ExploreTab.endRetap();
        return result;
    }

    @Test public void onlyExplicitModesReplaceTheNativeRetap() {
        assertEquals(ExploreTab.NATIVE, retap(Settings.EXPLORE_TAB_TAP_ACTION.defaultValue));
        assertEquals(ExploreTab.NATIVE, retap("unknown"));
        assertEquals(ExploreTab.SCROLL, retap("scroll_top"));
        scrolled = true;
        assertEquals(ExploreTab.SCROLL, retap("scroll_then_search"));
        assertEquals(0, searches);
        assertEquals(ExploreTab.SEARCH, retap("search"));
        assertTrue(keyboard);
        scrolled = false;
        SharedPref.setBooleanPref(Settings.EXPLORE_TAP_SEARCH_KEYBOARD.key, false);
        assertEquals(ExploreTab.SEARCH, retap("scroll_then_search"));
        assertFalse(keyboard);
        assertTrue(ExploreTab.showKeyboard());
        assertEquals(ExploreTab.NATIVE, ExploreTab.onRetap(grid, this, "open"));
        assertEquals(2, searches);
    }

    @Test public void switchWaitsForExploreAndAnotherTabCancelsIt() {
        ExploreTab.onTabClick(activity, Tab.SEARCH, false);
        ExploreTab.onResume(grid, this, "open");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, searches);
        SharedPref.setBooleanPref(Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS.key, true);
        ExploreTab.onTabClick(activity, Tab.SEARCH, false);
        ExploreTab.onResume(grid, this, "open");
        ExploreTab.onTabClick(activity, Tab.FEED, false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, searches);
        ExploreTab.onTabClick(activity, Tab.SEARCH, false);
        shadowOf(Looper.getMainLooper()).idleFor(2, java.util.concurrent.TimeUnit.SECONDS);
        ExploreTab.onResume(grid, this, "open");
        ExploreTab.onResume(grid, this, "open");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, searches);
    }

    @Test public void disabledExploreAndMissingPatchKeepNativeBehavior() {
        SettingsStatus.exploreTab = false;
        assertEquals(ExploreTab.NATIVE, retap("search"));
        SettingsStatus.exploreTab = SettingsStatus.disableExplore = true;
        SharedPref.setBooleanPref(Settings.DISABLE_EXPLORE.key, true);
        assertEquals(ExploreTab.NATIVE, retap("search"));
        assertEquals(0, searches);
    }

    public void setLoading(boolean value) { loading = value; }

    public void pull() {
        if (ExploreTab.allowRefresh(this, "pull", grid, this, "setLoading")) refreshes++;
    }

    public void reload() {
        if (ExploreTab.allowRefresh(this, "reload", grid, null, null)) refreshes++;
    }

    @Test public void onlyTabTriggeredReloadsAskAndApprovalReplaysOnce() {
        SharedPref.setBooleanPref(Settings.EXPLORE_CONFIRM_REFRESH.key, true);
        reload();
        assertEquals(1, refreshes);
        ExploreTab.onTabClick(activity, Tab.SEARCH, true);
        reload();
        ExploreTab.endRetap();
        assertEquals(1, refreshes);
        getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, refreshes);
    }

    @Test public void pullAsksOnceAndCancelStopsTheSpinner() {
        pull();
        assertEquals(1, refreshes);
        SharedPref.setBooleanPref(Settings.EXPLORE_CONFIRM_REFRESH.key, true);
        loading = true;
        pull();
        AlertDialog prompt = getLatestAlertDialog();
        pull();
        assertSame(prompt, getLatestAlertDialog());
        prompt.cancel();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(loading);
        assertEquals(1, refreshes);
        pull();
        getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, refreshes);
    }
}
