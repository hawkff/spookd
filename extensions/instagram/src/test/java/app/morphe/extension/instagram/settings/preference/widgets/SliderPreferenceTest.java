package app.morphe.extension.instagram.settings.preference.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class SliderPreferenceTest {
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        // Robolectric replaces the Application between tests. Drop the store cached by the previous one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    @Test
    public void aRowRecycledFromAnotherSliderTakesItsRangeAndSavesToItsOwnSetting() {
        SliderPreference opacity = new SliderPreference(context, Settings.FLOATING_TAB_BAR_GLASS_OPACITY, 100,
                String::valueOf, () -> { });
        SliderPreference blur = new SliderPreference(context, Settings.FLOATING_TAB_BAR_GLASS_BLUR, 32,
                String::valueOf, () -> { });
        ViewGroup parent = new FrameLayout(context);

        View row = opacity.getView(null, parent);
        assertEquals(100, seekBar(row).getMax());
        View recycled = blur.getView(row, parent);

        assertSame(row, recycled);
        SeekBar bar = seekBar(recycled);
        assertEquals(32, bar.getMax());
        assertEquals(16, bar.getProgress());

        // Accessibility moves save at once, through the listener of the row's current slider.
        assertTrue(bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        assertTrue(bar.getProgress() > 16);
        assertEquals(String.valueOf(bar.getProgress()), SharedPref.getStringPref(Settings.FLOATING_TAB_BAR_GLASS_BLUR));
        assertEquals(Settings.FLOATING_TAB_BAR_GLASS_OPACITY.defaultValue,
                SharedPref.getStringPref(Settings.FLOATING_TAB_BAR_GLASS_OPACITY));
    }

    private static SeekBar seekBar(View view) {
        SeekBar found = find(view);
        assertNotNull(found);
        return found;
    }

    private static SeekBar find(View view) {
        if (view instanceof SeekBar) return (SeekBar) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            SeekBar found = find(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
