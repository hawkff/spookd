package app.morphe.extension.instagram.patches.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class GlassTabBarDrawableTest {
    private static final GlassStyle HIDDEN = new GlassStyle(50, 16, 50, false, true);
    private static final GlassStyle LIGHT = new GlassStyle(50, 16, 50, true, false);

    @Test
    public void activePillIsTranslucentWhiteOnADarkBarAndTranslucentBlackOnALightOne() {
        // Instagram's own pill colors for a dark and a light bar.
        assertEquals(Color.argb(36, 255, 255, 255), GlassTabBarDrawable.activePillColor(0xff25292e, GlassStyle.DEFAULT));
        assertEquals(Color.argb(20, 0, 0, 0), GlassTabBarDrawable.activePillColor(0xfff0f2f5, GlassStyle.DEFAULT));
    }

    @Test
    public void lightGlassGivesADarkBarTheHighlightOfALightOne() {
        assertEquals(Color.argb(20, 0, 0, 0), GlassTabBarDrawable.activePillColor(0xff25292e, LIGHT));
        assertEquals(Color.argb(20, 0, 0, 0), GlassTabBarDrawable.activePillColor(0xfff0f2f5, LIGHT));

        GradientDrawable pill = new GradientDrawable();
        LayerDrawable layer = new LayerDrawable(new Drawable[]{pill});
        GlassTabBarDrawable.repaintActivePills(true, LIGHT);
        try {
            GlassTabBarDrawable.paintActivePill(layer, 0xff25292e, true);
            assertEquals(Color.argb(20, 0, 0, 0), shownPillColor(layer));
        } finally {
            GlassTabBarDrawable.repaintActivePills(false, GlassStyle.DEFAULT);
        }
    }

    @Test
    public void previewTabsAreDarkOnLightGlassInDarkMode() {
        assertEquals(Color.WHITE, GlassTabBarPreview.tabColor(true, GlassStyle.DEFAULT));
        assertEquals(Color.BLACK, GlassTabBarPreview.tabColor(true, LIGHT));
        assertEquals(Color.BLACK, GlassTabBarPreview.tabColor(false, GlassStyle.DEFAULT));
    }

    @Test
    public void hiddenHighlightIsClearOnGlassAndInstagramsOwnWithoutIt() {
        int instagramColor = 0xff25292e;
        GradientDrawable pill = new GradientDrawable();
        LayerDrawable layer = new LayerDrawable(new Drawable[]{pill});
        GlassTabBarDrawable.repaintActivePills(true, HIDDEN);
        try {
            GlassTabBarDrawable.paintActivePill(layer, instagramColor, true);
            assertEquals(Color.TRANSPARENT, shownPillColor(layer));

            GlassTabBarDrawable.repaintActivePills(false, HIDDEN);
            assertEquals(instagramColor, shownPillColor(layer));
        } finally {
            GlassTabBarDrawable.repaintActivePills(false, GlassStyle.DEFAULT);
        }
    }

    @Test
    public void defaultStyleKeepsTheTintsFromBeforeTheStyleSettings() {
        GlassTabBarDrawable dark = floating(true, GlassStyle.DEFAULT);
        assertEquals(Color.argb(140, 0, 0, 0), dark.tintColor(true));
        assertEquals(Color.argb(224, 0, 0, 0), dark.tintColor(false));
        GlassTabBarDrawable light = floating(false, GlassStyle.DEFAULT);
        assertEquals(Color.argb(166, 255, 255, 255), light.tintColor(true));
        assertEquals(Color.argb(224, 255, 255, 255), light.tintColor(false));
        GlassTabBarDrawable.Flat reels = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.BLACK), 30, 60);
        assertEquals(Color.argb(190, 0, 0, 0), reels.glass.tintColor(false));
    }

    @Test
    public void lightGlassTintsWhiteInDarkModeAndOpacityScalesTheTint() {
        GlassTabBarDrawable light = floating(true, new GlassStyle(50, 16, 50, true, false));
        assertEquals(Color.argb(140, 255, 255, 255), light.tintColor(true));

        GlassTabBarDrawable clear = floating(true, new GlassStyle(0, 16, 50, false, false));
        assertEquals(Color.argb(0, 0, 0, 0), clear.tintColor(true));
        GlassTabBarDrawable solid = floating(true, new GlassStyle(100, 16, 50, false, false));
        assertEquals(Color.argb(255, 0, 0, 0), solid.tintColor(false));
    }

    private static GlassTabBarDrawable floating(boolean night, GlassStyle style) {
        GlassTabBarDrawable drawable = GlassTabBarDrawable.wrap(new InsetDrawable(new GradientDrawable(), 30, 0, 30, 60));
        drawable.setBounds(0, 0, 1080, 198);
        drawable.update(night, style);
        return drawable;
    }

    @Test
    public void glassChangesRepaintTheHighlightInsideInstagramsContainers() {
        // Built in Instagram's order: color, layer, state list (which clones the pill), then the hook.
        int instagramColor = 0xff25292e;
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(instagramColor);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{pill});
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected}, layer);
        GlassTabBarDrawable.paintActivePill(layer, instagramColor, false);
        assertEquals(instagramColor, shownPillColor(layer));

        GlassTabBarDrawable.repaintActivePills(true, GlassStyle.DEFAULT);
        assertEquals(Color.argb(36, 255, 255, 255), shownPillColor(layer));

        GlassTabBarDrawable.repaintActivePills(false, GlassStyle.DEFAULT);
        assertEquals(instagramColor, shownPillColor(layer));
    }

    private static int shownPillColor(LayerDrawable layer) {
        return ((GradientDrawable) layer.getDrawable(0)).getColor().getDefaultColor();
    }

    @Test
    public void reelsFirstBarGetsTheCapsuleWithoutAnEarlierFloatingBar() {
        // No floating background was wrapped before: Reels is the first tab shown.
        GlassTabBarDrawable.Flat flat = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.BLACK), 30, 60);

        flat.setBounds(0, 0, 1080, 198);

        assertEquals(new Rect(30, 0, 1050, 138), flat.glass.getDrawable().getBounds());
    }

    @Test
    public void flatBarSurvivesInstagramsColorChanges() {
        GlassTabBarDrawable.Flat flat = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.BLACK), 30, 60);
        View bar = new View(RuntimeEnvironment.getApplication());
        bar.setBackground(flat);

        bar.setBackgroundColor(Color.DKGRAY);

        assertSame(flat, bar.getBackground());
        assertEquals(Color.DKGRAY, flat.getColor());
    }

    @Test
    public void flatBarRebuiltWithNewInsetsKeepsItsColorAndMovesTheCapsule() {
        GlassTabBarDrawable.Flat flat = GlassTabBarDrawable.wrapFlat(new ColorDrawable(Color.DKGRAY), 30, 60);
        assertTrue(flat.hasInsets(30, 60));
        assertFalse(flat.hasInsets(30, 120));

        GlassTabBarDrawable.Flat moved = GlassTabBarDrawable.wrapFlat(flat, 30, 120);
        moved.setBounds(0, 0, 1080, 198);

        assertEquals(Color.DKGRAY, moved.getColor());
        assertEquals(new Rect(30, 0, 1050, 78), moved.glass.getDrawable().getBounds());
    }
}
