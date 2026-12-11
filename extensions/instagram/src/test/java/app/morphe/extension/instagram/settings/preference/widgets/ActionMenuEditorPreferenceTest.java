/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class ActionMenuEditorPreferenceTest {
    @Test
    public void tappingASectionRowOpensItsEditor() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        // Robolectric replaces the Application between tests. Drop the store cached by the previous one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);

        new ActionMenuEditorPreference(host).onClick();
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog sections = ShadowAlertDialog.getLatestAlertDialog();
        ListView list = sections.getListView();
        View row = list.getAdapter().getView(0, null, list);

        // A focusable child makes the list drop row taps before they reach the click listener.
        assertFalse(row.hasExplicitFocusable());
        list.performItemClick(row, 0, 0);
        shadowOf(Looper.getMainLooper()).idle();

        AlertDialog editor = ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(sections, editor);
        assertTrue(editor.isShowing());
    }
}
