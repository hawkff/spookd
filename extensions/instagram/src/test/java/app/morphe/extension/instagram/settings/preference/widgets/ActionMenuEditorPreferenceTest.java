/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class ActionMenuEditorPreferenceTest {
    private Activity host;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        // Robolectric replaces the Application between tests. Drop the store cached by the previous one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private AlertDialog openSections() {
        new ActionMenuEditorPreference(host).onClick();
        idle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private static void layOut(AlertDialog dialog) {
        View decor = dialog.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 1080, 1920);
    }

    /** A tap on {@code target}'s center, sent through {@code list} as a finger would. */
    private static void tap(ListView list, View target) {
        int[] listAt = new int[2];
        int[] targetAt = new int[2];
        list.getLocationInWindow(listAt);
        target.getLocationInWindow(targetAt);
        float x = targetAt[0] - listAt[0] + target.getWidth() / 2f;
        float y = targetAt[1] - listAt[1] + target.getHeight() / 2f;
        long time = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(time, time + 50, MotionEvent.ACTION_UP, x, y, 0);
        list.dispatchTouchEvent(down);
        list.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        idle();
    }

    private static <T extends View> T child(View row, Class<T> type) {
        ViewGroup group = (ViewGroup) row;
        for (int i = 0; i < group.getChildCount(); i++) {
            // Exact class: the check box is a TextView too.
            if (group.getChildAt(i).getClass() == type) return type.cast(group.getChildAt(i));
        }
        throw new AssertionError("No " + type.getSimpleName() + " in the row");
    }

    @Test
    public void tappingASectionRowOpensItsEditorWithTheKeyboardAllowed() {
        AlertDialog sections = openSections();
        ListView list = sections.getListView();
        View row = list.getAdapter().getView(0, null, list);

        // A focusable child makes the list drop row taps before they reach the click listener.
        assertFalse(row.hasExplicitFocusable());
        list.performItemClick(row, 0, 0);
        idle();

        AlertDialog editor = ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(sections, editor);
        assertTrue(editor.isShowing());
        // The name field sits in the title, where the dialog would otherwise keep the keyboard away.
        assertEquals(0, editor.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    }

    @Test
    public void aFingerOnTheCheckBoxHidesTheSectionAndOneOnTheNameEditsIt() {
        AlertDialog sections = openSections();
        layOut(sections);
        ListView list = sections.getListView();
        ActionMenuConfig.Section first = (ActionMenuConfig.Section) list.getAdapter().getItem(0);
        assertTrue(first.visible);

        tap(list, child(list.getChildAt(0), CheckBox.class));
        assertFalse(first.visible);
        assertSame(sections, ShadowAlertDialog.getLatestAlertDialog());

        layOut(sections);
        tap(list, child(list.getChildAt(0), TextView.class));
        assertNotSame(sections, ShadowAlertDialog.getLatestAlertDialog());
    }
}
