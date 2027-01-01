package app.morphe.extension.instagram.patches.userprofile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class ProfileJustWatchedTest {
    private final List<String> rows = new ArrayList<>();
    private final List<Integer> jumps = new ArrayList<>();
    private FrameLayout parent;
    private View grid;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        parent = new FrameLayout(RuntimeEnvironment.getApplication());
        grid = new View(parent.getContext());
        parent.addView(grid);
    }

    @Test
    public void disabledPatchDefaultSettingAndOrdinaryVisitsLeaveGridAlone() {
        String key = Settings.PROFILE_JUST_WATCHED.key;
        try {
            SettingsStatus.profileJustWatched = true;
            ProfileJustWatched.onGridReady(grid, "123");
            SharedPref.setBooleanPref(key, true);
            ProfileJustWatched.onGridReady(grid, null);
            ProfileJustWatched.onGridReady(grid, "_123");
            SettingsStatus.profileJustWatched = false;
            ProfileJustWatched.onGridReady(grid, "123");
            assertEquals(1, parent.getChildCount());
        } finally {
            SettingsStatus.profileJustWatched = false;
            SharedPref.setBooleanPref(key, false);
        }
    }

    @Test
    public void waitsForLoadedReelAndUsesCurrentAdapterPositionOnlyOnTap() {
        rows.add("header");
        rows.add("1234");
        ProfileJustWatched.attach(grid, "123_456", rows::indexOf, jumps::add);
        View button = parent.getChildAt(1);
        grid.layout(0, 0, 300, 500);
        assertEquals(View.GONE, button.getVisibility());
        rows.add("123");
        grid.requestLayout();
        grid.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, 300, 500);
        assertEquals(View.VISIBLE, button.getVisibility());
        assertTrue(jumps.isEmpty());
        rows.add(1, "draft");
        button.performClick();
        assertEquals(List.of(3), jumps);
        assertEquals(1, parent.getChildCount());
    }

    @Test
    public void missingReelAtTapDoesNotScrollToAnOldPosition() {
        rows.add("123");
        ProfileJustWatched.attach(grid, "123", rows::indexOf, jumps::add);
        grid.layout(0, 0, 300, 500);
        View button = parent.getChildAt(1);
        assertEquals(View.VISIBLE, button.getVisibility());
        rows.clear();
        button.performClick();
        assertTrue(jumps.isEmpty());
    }
}
