/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.story;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import app.morphe.extension.shared.Utils;

/** The viewer type lives in the stub, which tests only see at runtime, so it is reached by reflection. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class StoryButtonPauseTest {
    private Object viewer;
    private Field dialogOpen;
    private Method pause;

    @Before
    public void setUp() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Class<?> type = Class.forName("instagram.features.stories.fragment.ReelViewerFragment");
        viewer = type.getDeclaredConstructor().newInstance();
        dialogOpen = type.getField("spookdStoryDialogOpen");
        pause = StoryButton.class.getDeclaredMethod("pause", type, Consumer.class, Consumer.class);
        pause.setAccessible(true);
    }

    private Runnable pause(Consumer<Object> onPause, Consumer<Object> onResume) throws Exception {
        return (Runnable) pause.invoke(null, viewer, onPause, onResume);
    }

    @Test
    public void resumeRunsOnceAndClearsTheFlag() throws Exception {
        AtomicInteger resumes = new AtomicInteger();
        Runnable resume = pause(v -> {}, v -> resumes.incrementAndGet());
        assertTrue(dialogOpen.getBoolean(viewer));
        resume.run();
        resume.run();
        assertEquals(1, resumes.get());
        assertFalse(dialogOpen.getBoolean(viewer));
    }

    @Test
    public void aFailedPauseLeavesTheFlagClearAndResumesNothing() throws Exception {
        AtomicInteger resumes = new AtomicInteger();
        Runnable resume = pause(v -> {
            throw new IllegalStateException("native pause");
        }, v -> resumes.incrementAndGet());
        assertFalse(dialogOpen.getBoolean(viewer));
        resume.run();
        assertEquals(0, resumes.get());
    }

    @Test
    public void aFailedResumeStillClearsTheFlagAndDoesNotThrow() throws Exception {
        Runnable resume = pause(v -> {}, v -> {
            throw new IllegalStateException("native resume");
        });
        resume.run();
        assertFalse(dialogOpen.getBoolean(viewer));
    }
}
