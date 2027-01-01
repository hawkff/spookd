package app.morphe.extension.instagram.patches.userprofile;

import static app.morphe.extension.instagram.utils.IgStr.str;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class ProfileJustWatchedTest {
    private final List<String> rows = new ArrayList<>();
    private final List<Integer> jumps = new ArrayList<>();
    private FrameLayout parent;
    private ActivityController<Activity> host;
    private int windowVisibility = View.VISIBLE;
    private View grid;
    private Button button;
    private Object fetcher = new Object();
    private String gridKey = "latest", cursor = "first";
    private boolean active = true, loading, fail, invalidated;
    private int requests;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        host = Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);
        parent = new FrameLayout(host.get());
        grid = new View(host.get()) {
            @Override public int getWindowVisibility() { return windowVisibility; }
        };
        parent.addView(grid);
        host.get().setContentView(parent);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(grid.isAttachedToWindow());
        assertTrue(grid.isShown());
    }

    @After
    public void close() {
        host.pause().stop().destroy();
    }

    private void attach() {
        ProfileJustWatched.attach(grid, "123_456", rows::indexOf, jumps::add,
                () -> invalidated ? null : new ProfileJustWatched.Page(fetcher, gridKey, cursor, rows.size(), loading, active),
                current -> {
                    requests++;
                    if (fail) throw new IllegalStateException();
                    loading = true;
                });
        button = (Button) parent.getChildAt(1);
        grid.layout(0, 0, 300, 500);
    }

    private void poll() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
    }

    private void completePage(String item) {
        rows.add(item);
        cursor = "next" + requests;
        loading = false;
        poll();
    }

    @Test
    public void disabledPatchDefaultSettingAndOrdinaryVisitsLeaveGridAlone() {
        String key = Settings.PROFILE_JUST_WATCHED.key;
        Object fragment = new Object();
        try {
            SettingsStatus.profileJustWatched = true;
            ProfileJustWatched.onGridReady(grid, "123", fragment);
            SharedPref.setBooleanPref(key, true);
            ProfileJustWatched.onGridReady(grid, null, fragment);
            ProfileJustWatched.onGridReady(grid, "_123", fragment);
            SettingsStatus.profileJustWatched = false;
            ProfileJustWatched.onGridReady(grid, "123", fragment);
            assertEquals(1, parent.getChildCount());
        } finally {
            SettingsStatus.profileJustWatched = false;
            SharedPref.setBooleanPref(key, false);
        }
    }

    @Test
    public void normalPaginationChangesFindToJustWatchedWithoutRequestingOrJumping() {
        rows.add("header");
        rows.add("1234");
        attach();
        assertEquals(View.VISIBLE, button.getVisibility());
        assertEquals(str("spookd_find_reel"), button.getText());
        poll();
        rows.add("123");
        cursor = null;
        grid.layout(0, 0, 300, 501);
        assertEquals(str("spookd_just_watched_button"), button.getText());
        assertTrue(jumps.isEmpty());
        rows.add(1, "draft");
        button.performClick();
        assertEquals(List.of(3), jumps);
        assertEquals(0, requests);
        assertEquals(1, parent.getChildCount());
    }

    @Test
    public void staleJustWatchedTapDoesNotStartFindOrScrollToOldPosition() {
        rows.add("123");
        attach();
        rows.clear();
        button.performClick();
        assertEquals(0, requests);
        assertTrue(jumps.isEmpty());
    }

    @Test
    public void findWaitsForEachPageAndStopsAtFirstExactMatch() {
        attach();
        button.performClick();
        assertEquals(str("spookd_cancel"), button.getText());
        poll();
        assertEquals(1, requests);
        completePage("1234");
        assertEquals(2, requests);
        completePage("123");
        poll();
        assertEquals(List.of(1), jumps);
        assertEquals(2, requests);
        assertEquals(1, parent.getChildCount());
    }

    @Test
    public void cancelLeavesTheNativePageAloneAndDoesNotJumpWhenItArrives() {
        attach();
        button.performClick();
        button.performClick();
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void stopsAfterFivePagesEvenWithMoreAvailable() {
        attach();
        button.performClick();
        for (int i = 0; i < 5; i++) completePage("other" + i);
        assertEquals(5, requests);
        assertEquals(str("spookd_find_reel"), button.getText());
        assertTrue(jumps.isEmpty());
    }

    @Test
    public void changedGridKeyCannotContinueEvenWithTheSameFetcherAndAMatch() {
        attach();
        button.performClick();
        gridKey = "trials";
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void invalidatedAccountOrSourceStopsBeforeUsingANewMatch() {
        attach();
        button.performClick();
        invalidated = true;
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
        assertEquals(View.GONE, button.getVisibility());
    }

    @Test
    public void replacedFetcherCannotContinue() {
        attach();
        button.performClick();
        fetcher = new Object();
        completePage("other");
        assertEquals(1, requests);
    }

    @Test
    public void preloadedGridRequiresAnActiveTabOnTap() {
        active = false;
        attach();
        button.performClick();
        assertEquals(0, requests);
        active = true;
        button.performClick();
        assertEquals(1, requests);
        button.performClick();
    }

    @Test
    public void invisibleWindowStopsBeforeOpeningTheMatch() {
        attach();
        button.performClick();
        windowVisibility = View.INVISIBLE;
        completePage("123");
        assertEquals(1, requests);
        assertTrue(jumps.isEmpty());
    }

    @Test
    public void inactiveGridCannotResumeAnOldSearch() {
        attach();
        button.performClick();
        active = false;
        poll();
        active = true;
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void switchingAwayAndBackBeforeTheNextPollCancelsTheJump() {
        attach();
        button.performClick();
        ProfileJustWatched.onTabHidden(grid);
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void detachCancelsEvenIfReattachedBeforeTheNextPoll() {
        attach();
        button.performClick();
        parent.removeView(grid);
        parent.addView(grid, 0);
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void cursorBeforeAdapterCommitStillJumpsWithoutAnotherTap() {
        attach();
        button.performClick();
        loading = false;
        cursor = "second";
        poll();
        assertEquals(1, requests);
        rows.add("123");
        poll();
        assertEquals(List.of(0), jumps);
        assertEquals(1, requests);
    }

    @Test
    public void rowsWithoutANewCursorCannotTriggerDuplicateRequests() {
        attach();
        button.performClick();
        rows.add("extra");
        loading = false;
        poll();
        assertEquals(1, requests);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertEquals(1, requests);
        assertEquals(str("spookd_find_reel"), button.getText());
    }

    @Test
    public void theLastPageWaitsForItsSubmittedRowsBeforeReportingNoMatch() {
        rows.add("footer");
        attach();
        button.performClick();
        cursor = null;
        // The native snapshot stays busy until the adapter has committed the submitted list.
        poll();
        assertEquals(str("spookd_cancel"), button.getText());
        rows.set(0, "123");
        loading = false;
        poll();
        assertEquals(List.of(0), jumps);
        assertEquals(1, requests);
    }

    @Test
    public void anEmptyFinalPageEndsTheSearchWithoutWaitingForATimeout() {
        attach();
        button.performClick();
        loading = false;
        cursor = null;
        poll();
        assertEquals(1, requests);
        assertEquals(View.GONE, button.getVisibility());
        completePage("123");
        assertTrue(jumps.isEmpty());
    }

    @Test
    public void noRequestsWhileBusyOrAfterExhaustion() {
        attach();
        loading = true;
        button.performClick();
        assertEquals(0, requests);
        loading = false;
        grid.layout(0, 0, 300, 501);
        button.performClick();
        loading = false;
        rows.add("other");
        cursor = null;
        poll();
        assertEquals(1, requests);
        assertEquals(View.GONE, button.getVisibility());
    }

    @Test
    public void timedOutPageCannotResumeOrJump() {
        attach();
        button.performClick();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        completePage("123");
        assertTrue(jumps.isEmpty());
        assertEquals(1, requests);
    }

    @Test
    public void requestFailureStopsWithoutRetrying() {
        attach();
        fail = true;
        button.performClick();
        completePage("other");
        assertEquals(1, requests);
        assertEquals(str("spookd_find_reel"), button.getText());
    }
}
