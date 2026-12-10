package app.morphe.extension.instagram.patches.navigation;

import static org.junit.Assert.assertEquals;

import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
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
}
