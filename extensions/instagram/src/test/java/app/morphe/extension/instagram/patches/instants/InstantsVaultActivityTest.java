/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.instants;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.instagram.db.SpookdInstantsDb;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class InstantsVaultActivityTest {
    private SpookdInstantsDb db;

    @Before
    public void openDatabase() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        db = SpookdInstantsDb.getInstance(RuntimeEnvironment.getApplication());
    }

    @After
    public void closeDatabase() {
        db.close();
        ReflectionHelpers.setStaticField(SpookdInstantsDb.class, "sInstance", null);
    }

    @Test
    public void deletingTheSelectionKeepsTheOtherInstants() throws Exception {
        db.insertOrIgnore("1", "alice", "11", "https://example.invalid/1.jpg", null, false, null, null);
        db.insertOrIgnore("2", "alice", "11", "https://example.invalid/2.jpg", null, false, null, null);

        try (var host = Robolectric.buildActivity(Activity.class).create()) {
            Activity activity = host.get();
            InstantsVaultActivity.setupOnActivity(activity);
            host.start().resume();
            finishStoreJobs();

            View content = activity.findViewById(android.R.id.content);
            assertFalse(InstantsVaultActivity.handleBackPressed(activity));
            assertTrue(firstTile(content).performLongClick());
            assertTrue(InstantsVaultActivity.handleBackPressed(activity));
            assertFalse(InstantsVaultActivity.handleBackPressed(activity));

            assertTrue(firstTile(content).performLongClick());
            ViewGroup screen = (ViewGroup) ((ViewGroup) content).getChildAt(0);
            Button delete = (Button) screen.getChildAt(screen.getChildCount() - 1);
            assertTrue(delete.isEnabled());
            delete.performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            finishStoreJobs();

            List<String[]> left = db.getAll();
            assertEquals(1, left.size());
            assertFalse(InstantsVaultActivity.handleBackPressed(activity));
        }
    }

    /** The rows load and delete on the store's thread and reach the screen on the main thread. */
    private static void finishStoreJobs() throws InterruptedException {
        Executor jobs = ReflectionHelpers.getStaticField(InstantsVaultActivity.class, "storeJobs");
        CountDownLatch done = new CountDownLatch(1);
        jobs.execute(done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** The first Instant; the search field above the grid can be held too, but is no frame. */
    private static View firstTile(View root) {
        View tile = search(root);
        assertNotNull(tile);
        return tile;
    }

    private static View search(View view) {
        if (view instanceof FrameLayout && view.isLongClickable()) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = search(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
