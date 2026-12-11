/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.actionbutton;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class ActionGhostIconTest {
    private static final String RESOURCE =
            "patches/src/main/resources/instagram/settings/drawable/spookd_action_ghost.xml";

    @Test
    public void rendersAt1xAnd3xInsideTheIconBox() {
        for (int density = 1; density <= 3; density += 2) {
            int size = 24 * density;
            ActionGhostIcon icon = new ActionGhostIcon(size);
            icon.setTint(Color.WHITE);
            icon.setBounds(0, 0, size, size);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            icon.draw(new Canvas(bitmap));

            assertEquals(size, icon.getIntrinsicWidth());
            // The stroked dome's top sits on the center column, the hem's corners near the bottom.
            assertTrue("dome at " + density + "x", Color.alpha(bitmap.getPixel(size / 2, 3 * density)) > 0);
            assertTrue("side at " + density + "x", Color.alpha(bitmap.getPixel(4 * density, 15 * density)) > 0);
            // Outside the outline and between the eyes stays clear.
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)));
            assertEquals(0, Color.alpha(bitmap.getPixel(size / 2, 15 * density)));
            assertEquals(Color.WHITE, bitmap.getPixel(size / 2, 3 * density) | 0xff000000);
        }
    }

    @Test
    public void alphaSurvivesTintAndStateChanges() {
        ActionGhostIcon icon = new ActionGhostIcon(24);
        icon.setAlpha(96);
        icon.setTint(Color.WHITE);
        icon.setState(new int[]{android.R.attr.state_pressed});
        assertEquals(96, icon.getAlpha());

        int size = 24;
        icon.setBounds(0, 0, size, size);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.draw(new Canvas(bitmap));
        int dome = Color.alpha(bitmap.getPixel(size / 2, 3));
        assertTrue("drawn at alpha " + dome, dome > 0 && dome <= 96);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsCommandsTheParserDoesNotDraw() {
        ActionGhostIcon.parse("M0,0A1,1 0 0 1 2,2");
    }

    @Test
    public void vectorResourceDrawsTheSamePath() throws Exception {
        File root = new File(System.getProperty("user.dir")).getAbsoluteFile();
        while (!new File(root, RESOURCE).isFile()) {
            root = root.getParentFile();
            if (root == null) throw new AssertionError("Missing " + RESOURCE);
        }
        String xml = new String(Files.readAllBytes(new File(root, RESOURCE).toPath()), StandardCharsets.UTF_8);
        Matcher pathData = Pattern.compile("android:pathData=\"([^\"]*)\"").matcher(xml);
        assertTrue(pathData.find());
        assertEquals(ActionGhostIcon.PATH_DATA, pathData.group(1));
        assertTrue(xml.contains("android:strokeWidth=\"" + (int) ActionGhostIcon.STROKE + "\""));
    }
}
