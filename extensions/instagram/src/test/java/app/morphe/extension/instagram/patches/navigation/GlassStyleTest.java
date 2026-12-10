package app.morphe.extension.instagram.patches.navigation;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class GlassStyleTest {

    @Test
    public void savedDefaultsAreTheDefaultStyle() {
        assertEquals(GlassStyle.DEFAULT.opacity, Integer.parseInt(Settings.FLOATING_TAB_BAR_GLASS_OPACITY.defaultValue));
        assertEquals(GlassStyle.DEFAULT.blurDp, Integer.parseInt(Settings.FLOATING_TAB_BAR_GLASS_BLUR.defaultValue));
        assertEquals(GlassStyle.DEFAULT.rim, Integer.parseInt(Settings.FLOATING_TAB_BAR_GLASS_RIM.defaultValue));
        assertEquals(Settings.FLOATING_TAB_BAR_GLASS_LIGHT.defaultValue, GlassStyle.DEFAULT.light);
        assertEquals(Settings.FLOATING_TAB_BAR_GLASS_HIDE_HIGHLIGHT.defaultValue, GlassStyle.DEFAULT.hideHighlight);
    }

    @Test
    public void defaultStyleKeepsTheBarsAlphasAndBlur() {
        // The bar's tint alphas (dark, light, opaque, Reels) and rim alphas before the style settings.
        for (int alpha : new int[]{140, 166, 224, 190}) {
            assertEquals(alpha, GlassStyle.DEFAULT.tintAlpha(alpha));
        }
        for (int alpha : new int[]{72, 16, 230, 20}) {
            assertEquals(alpha, GlassStyle.DEFAULT.rimAlpha(alpha));
        }
        assertEquals(16, GlassStyle.DEFAULT.blurDp);
    }

    @Test
    public void percentMapsToAlphaFromClearThroughTheBarsOwnToOpaque() {
        assertEquals(0, GlassStyle.scale(140, 0));
        assertEquals(70, GlassStyle.scale(140, 25));
        assertEquals(140, GlassStyle.scale(140, 50));
        assertEquals(198, GlassStyle.scale(140, 75));
        assertEquals(255, GlassStyle.scale(140, 100));
        assertEquals(0, new GlassStyle(50, 16, 0, false, false).rimAlpha(230));
    }

    @Test
    public void storedNumbersOutsideTheRangeFallBackToTheDefault() {
        assertEquals(32, Pref.wholeNumber("32", GlassStyle.MAX_BLUR_DP, Settings.FLOATING_TAB_BAR_GLASS_BLUR));
        assertEquals(16, Pref.wholeNumber("33", GlassStyle.MAX_BLUR_DP, Settings.FLOATING_TAB_BAR_GLASS_BLUR));
        assertEquals(16, Pref.wholeNumber("-1", GlassStyle.MAX_BLUR_DP, Settings.FLOATING_TAB_BAR_GLASS_BLUR));
        assertEquals(50, Pref.wholeNumber("lots", GlassStyle.MAX_PERCENT, Settings.FLOATING_TAB_BAR_GLASS_OPACITY));
        assertEquals(50, Pref.wholeNumber(null, GlassStyle.MAX_PERCENT, Settings.FLOATING_TAB_BAR_GLASS_OPACITY));
    }
}
