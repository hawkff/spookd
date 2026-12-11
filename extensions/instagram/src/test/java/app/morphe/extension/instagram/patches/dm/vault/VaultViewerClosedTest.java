/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm.vault;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.WindowManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class VaultViewerClosedTest {
    /** An activity whose windows cannot be made, so no dialog can be shown over it. */
    public static final class NoWindows extends Activity {
        @Override
        public Object getSystemService(String name) {
            if (Context.WINDOW_SERVICE.equals(name)) throw new IllegalStateException("no window manager");
            return super.getSystemService(name);
        }
    }

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @Test
    public void aViewerThatCannotBeShownReportsClosedAtOnce() {
        // Not created, so only the viewer asks for a window manager.
        Activity activity = Robolectric.buildActivity(NoWindows.class).get();
        AtomicInteger closed = new AtomicInteger();
        VaultViewer.showFor(activity, null, true, Runnable::run, closed::incrementAndGet);
        assertEquals(1, closed.get());
    }

    @Test
    public void aZoomedPhotoPansOnlyAsFarAsItsShownEdges() {
        // A 1920x1080 photo fitted into a 1080x1920 view, zoomed 2x: 2160 wide and 1215 high.
        float fit = Math.min(1080f / 1920, 1920f / 1080);
        assertEquals(540f, VaultViewer.panLimit(1920 * fit * 2, 1080), 0.5f);
        assertEquals(0f, VaultViewer.panLimit(1080 * fit * 2, 1920), 0f);
    }

    @Test
    public void onlyASecureViewerKeepsItselfOutOfScreenshots() {
        for (boolean secure : new boolean[]{true, false}) {
            ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup();
            VaultViewer.showFor(host.get(), null, secure, Runnable::run, () -> {});
            Map<Activity, VaultViewer> shown = ReflectionHelpers.getStaticField(VaultViewer.class, "shown");
            int flags = shown.get(host.get()).getWindow().getAttributes().flags;
            assertEquals(secure, (flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            VaultViewer.close(host.get());
        }
    }

    @Test
    public void destroyingTheHostClosesTheViewerOnce() {
        ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup();
        AtomicInteger closed = new AtomicInteger();
        VaultViewer.showFor(host.get(), null, true, Runnable::run, closed::incrementAndGet);
        assertEquals(0, closed.get());
        host.pause().stop().destroy();
        // Dialogs deliver their dismiss listener through the main looper.
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, closed.get());
    }
}
