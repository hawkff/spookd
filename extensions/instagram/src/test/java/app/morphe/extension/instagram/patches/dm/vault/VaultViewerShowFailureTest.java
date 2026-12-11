/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm.vault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowWindowManagerImpl;
import org.robolectric.util.ReflectionHelpers;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.shared.Utils;

/** The viewer is built and listed, then its window is refused: the listing must go and completion run at once. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE, shadows = VaultViewerShowFailureTest.RefusingWindows.class)
public final class VaultViewerShowFailureTest {
    @Implements(className = "android.view.WindowManagerImpl", isInAndroidSdk = false)
    public static class RefusingWindows extends ShadowWindowManagerImpl {
        @Implementation
        @Override
        public void addView(View view, ViewGroup.LayoutParams params) {
            throw new WindowManager.BadTokenException("window refused");
        }
    }

    @Test
    public void aViewerWhoseWindowIsRefusedReportsClosedAndIsNotKept() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        // Created but never shown, so only the viewer asks for a window.
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        AtomicInteger closed = new AtomicInteger();

        VaultViewer.showFor(activity, null, true, Runnable::run, closed::incrementAndGet);

        assertEquals(1, closed.get());
        Map<?, ?> shown = ReflectionHelpers.getStaticField(VaultViewer.class, "shown");
        assertFalse(shown.containsKey(activity));
    }
}
