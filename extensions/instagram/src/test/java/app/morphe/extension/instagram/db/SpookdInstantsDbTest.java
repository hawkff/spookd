/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.db;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class SpookdInstantsDbTest {
    private SpookdInstantsDb db;

    @Before
    public void openDatabase() {
        db = SpookdInstantsDb.getInstance(RuntimeEnvironment.getApplication());
    }

    @After
    public void closeDatabase() {
        db.close();
        ReflectionHelpers.setStaticField(SpookdInstantsDb.class, "sInstance", null);
    }

    @Test
    public void duplicateCaptureKeepsOriginal() {
        String image = "https://example.invalid/first.jpg";
        String video = "https://example.invalid/first.mp4";
        db.insertOrIgnore("first", "author", "42", image, video, true, 1234L, "original");
        db.insertOrIgnore("first", "author", "42", "https://example.invalid/other.jpg",
                "https://example.invalid/other.mp4", true, 5678L, "replacement");
        db.close();

        List<String[]> saved = db.getAll();
        assertEquals(1, saved.size());
        String[] instant = saved.get(0);
        assertEquals("first", instant[0]);
        assertEquals(image, instant[2]);
        assertEquals(video, instant[3]);
        assertEquals("1234", instant[8]);
        assertEquals("original", instant[9]);

        db.insertOrIgnore("second", "author", "42", image, null, false, null, null);
        db.delete("first");
        List<String[]> left = db.getAll();
        assertEquals(1, left.size());
        assertEquals("second", left.get(0)[0]);
    }
}
