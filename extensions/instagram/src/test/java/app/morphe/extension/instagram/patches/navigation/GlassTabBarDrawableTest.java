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

    @Test
    public void activePillIsTranslucentWhiteOnADarkBarAndTranslucentBlackOnALightOne() {
        // Instagram's own pill colors for a dark and a light bar.
        assertEquals(Color.argb(36, 255, 255, 255), GlassTabBarDrawable.activePillColor(0xff25292e));
        assertEquals(Color.argb(20, 0, 0, 0), GlassTabBarDrawable.activePillColor(0xfff0f2f5));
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

        GlassTabBarDrawable.repaintActivePills(true);
        assertEquals(Color.argb(36, 255, 255, 255), shownPillColor(layer));

        GlassTabBarDrawable.repaintActivePills(false);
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
