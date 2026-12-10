package app.morphe.extension.instagram.patches.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class GlassTabBarDrawableTest {

    @Test
    public void activePillIsTranslucentWhiteOnADarkBarAndTranslucentBlackOnALightOne() {
        // Instagram's own pill colors for a dark and a light bar.
        assertEquals(Color.argb(36, 255, 255, 255), GlassTabBarDrawable.activePillColor(0xff25292e));
        assertEquals(Color.argb(20, 0, 0, 0), GlassTabBarDrawable.activePillColor(0xfff0f2f5));
    }

    @Test
    public void flatBarPlacesTheCapsuleWhereTheFloatingPillWas() {
        GlassTabBarDrawable.wrap(new InsetDrawable(new ColorDrawable(Color.GRAY), 30, 20, 30, 60));
        GlassTabBarDrawable.Flat flat = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.BLACK));
        assertNotNull(flat);

        flat.setBounds(0, 0, 1080, 198);

        assertEquals(new Rect(30, 0, 1050, 138), flat.glass.getDrawable().getBounds());
    }

    @Test
    public void flatBarSurvivesInstagramsColorChanges() {
        GlassTabBarDrawable.wrap(new InsetDrawable(new ColorDrawable(Color.GRAY), 30, 20, 30, 60));
        GlassTabBarDrawable.Flat flat = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.BLACK));
        View bar = new View(RuntimeEnvironment.getApplication());
        bar.setBackground(flat);

        bar.setBackgroundColor(Color.DKGRAY);

        assertSame(flat, bar.getBackground());
        assertEquals(Color.DKGRAY, flat.getColor());
    }
}
